#!/usr/bin/env bash
# End to end: real app on an emulator -> real gateway + Nginx on the host -> HTTPS client.
# Run inside an Android emulator session with sudo, nginx, curl and python3 available.
set -u
cd "$(dirname "$0")/.."
OUT=tests/out; mkdir -p $OUT; : > $OUT/result.txt
APK=app/build/outputs/apk/debug/app-debug.apk
PKG=com.simgamelabs.pocketnode
HOSTIP=10.0.2.2            # how the emulator sees this machine
USERNAME=owner; PASSWORD=correct-horse-battery
FAILED=0
log() { echo "$*" | tee -a $OUT/result.txt; }
check() { if [ "$2" = "$3" ]; then log "PASS $1"; else log "FAIL $1: expected '$3' got '$2'"; FAILED=1; fi; }

# --- VPS side ---
(cd vps-gateway && go build -o /tmp/pocketnode-gateway .)
DATA=$(mktemp -d)
CODE=$(/tmp/pocketnode-gateway pair -data $DATA -public-host $HOSTIP | grep '^pocketnode://')
start_gateway() { /tmp/pocketnode-gateway serve -data $DATA -public-host $HOSTIP >>$OUT/gateway.log 2>&1 & GW=$!; }
start_gateway
openssl req -x509 -newkey rsa:2048 -nodes -days 1 -subj "/CN=$HOSTIP" -addext "subjectAltName=IP:$HOSTIP" \
  -keyout $DATA/privkey.pem -out $DATA/fullchain.pem 2>/dev/null
sudo rm -f /etc/nginx/sites-enabled/default
sed -e "s/__VPS_IP__/$HOSTIP/g" -e "s#__CERT_DIR__#$DATA#g" deployment/nginx/pocketnode-https.conf | sudo tee /etc/nginx/conf.d/pocketnode.conf >/dev/null
sudo chmod 755 $DATA
sudo nginx -t 2>>$OUT/result.txt && sudo systemctl restart nginx; check "nginx config" $? 0

# --- phone side ---
adb shell settings put global hide_error_dialogs 1  # slow emulators show "Launcher isn't responding"
adb install -r $APK >/dev/null
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS
adb shell mkdir -p /sdcard/Documents/pnshare
adb shell "echo hello-from-phone > /sdcard/Documents/pnshare/hello.txt"
ui() { adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb exec-out cat /sdcard/u.xml; }
shot() { adb exec-out screencap -p > $OUT/$1.png; }
# tap a node whose text or content description matches exactly (case-insensitive)
tap() {
  local xy
  for _ in 1 2 3 4; do
    xy=$(ui | python3 -c '
import sys,re
want=sys.argv[1].lower()
for node in re.findall(r"<node [^>]*>",sys.stdin.read()):
    values=[v.lower() for v in re.findall(r" (?:text|content-desc)=\"([^\"]*)\"",node)]
    if want in values:
        a,b,c,d=map(int,re.search(r"bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]\"",node).groups())
        print((a+c)//2,(b+d)//2); break' "$1")
    if [ -n "$xy" ]; then adb shell input tap $xy; sleep 3; return 0; fi
    sleep 2
  done
  log "not found on screen: $1 | $(ui | grep -o 'text="[^"]\+"' | head -30 | tr '\n' ' ')"
  return 1
}
hide_keyboard() { if adb shell dumpsys input_method | grep -q "mInputShown=true"; then adb shell input keyevent 4; sleep 2; fi; }
# Compose text fields drop characters when a long string is injected at once, so type in pieces.
type_text() { local s="$1"; while [ -n "$s" ]; do adb shell "input text '${s:0:8}'"; s="${s:8}"; sleep 0.7; done; sleep 1; }
has() { ui | grep -qi "$1"; }
adb shell am start -n $PKG/.MainActivity >/dev/null; sleep 8
tap "Choose"; shot picker
if ! has "Documents"; then tap "Show roots"; tap "$(adb shell getprop ro.product.model | tr -d '\r')" || tap "sdk_gphone64_x86_64"; fi
tap "Documents"; tap "pnshare"; tap "Use this folder"; tap "Allow"
tap "Set up"; tap "Username (3–32 characters)"; type_text "$USERNAME"
tap "Password (12+ characters)"; type_text "$PASSWORD"; hide_keyboard; tap "Save"
adb shell input swipe 500 1800 500 600 300; sleep 2
tap "Pairing code from your VPS"; type_text "$CODE"; hide_keyboard; tap "Pair with VPS"; shot paired
has "Global address" || log "FAIL pairing was not accepted"
adb shell input swipe 500 600 500 2000 200; sleep 2
tap "Start hosting"; sleep 8; shot hosting
for _ in $(seq 1 20); do curl -s 127.0.0.1:9000/gateway/health | grep -q '"deviceOnline":true' && break; sleep 2; done
check "phone connected to gateway" "$(curl -s 127.0.0.1:9000/gateway/health | grep -o '"deviceOnline":true')" '"deviceOnline":true'
if ! curl -s 127.0.0.1:9000/gateway/health | grep -q '"deviceOnline":true'; then
  log "app screen: $(ui | grep -o 'text="[^"]\+"' | head -40 | tr '\n' ' ')"
fi

# --- browser side, through Nginx HTTPS ---
J=$DATA/jar
api() { curl -sk --max-time 60 -b $J -c $J -H "Host: $HOSTIP" "$@"; }
status() { api -o /dev/null -w '%{http_code}' "$@"; }
json() { python3 -c "import sys,json;print(json.load(sys.stdin)$1)"; }
BASE=https://127.0.0.1
check "unauthenticated list refused" "$(status $BASE/api/files)" 401
check "wrong password refused" "$(status -H 'Content-Type: application/json' -d '{"username":"owner","password":"nope-nope-nope"}' $BASE/api/login)" 401
LOGIN=$(api -D $DATA/headers -H 'Content-Type: application/json' -d "{\"username\":\"$USERNAME\",\"password\":\"$PASSWORD\"}" $BASE/api/login)
CSRF=$(echo "$LOGIN" | json '["csrfToken"]')
check "secure cookie" "$(grep -ci 'set-cookie:.*HttpOnly.*SameSite=Strict.*Secure' $DATA/headers)" 1
LIST=$(api $BASE/api/files); ROOT=$(echo "$LIST" | json '["rootId"]')
ID=$(echo "$LIST" | json '["items"][0]["id"]'); QID=$(python3 -c 'import sys,urllib.parse;print(urllib.parse.quote(sys.argv[1]))' "$ID")
check "list shows phone file" "$(echo "$LIST" | json '["items"][0]["name"]')" hello.txt
check "download" "$(api "$BASE/api/download?id=$QID")" hello-from-phone
check "range request" "$(api -r 0-4 "$BASE/api/download?id=$QID")" hello
check "range status" "$(status -r 0-4 "$BASE/api/download?id=$QID")" 206
check "change without CSRF refused" "$(status -H 'Content-Type: application/json' -d "{\"id\":\"$ID\"}" $BASE/api/delete)" 403
check "foreign origin refused" "$(status -H 'Origin: https://evil.example' $BASE/api/files)" 403
check "spoofed gateway header is replaced" "$(status -H 'X-PN-Tunnel: forged' $BASE/api/files)" 200
check "traversal refused" "$(status "$BASE/api/download?id=$(python3 -c 'import sys,urllib.parse;print(urllib.parse.quote(sys.argv[1]+"/../x"))' "$ROOT")")" 400
post() { api -H "X-CSRF-Token: $CSRF" -H 'Content-Type: application/json' -d "$2" "$BASE$1"; }
post /api/folders "{\"parent\":\"$ROOT\",\"name\":\"made-remotely\"}" >/dev/null
check "create folder" "$(adb shell ls /sdcard/Documents/pnshare | grep -c made-remotely)" 1
head -c 20000000 /dev/urandom > $DATA/big.bin
UP=$(post /api/upload/start "{\"name\":\"big.bin\",\"size\":20000000,\"parent\":\"$ROOT\"}" | json '["uploadId"]')
split -b 1048576 $DATA/big.bin $DATA/part.
T0=$(date +%s.%N)
for p in $DATA/part.*; do api -H "X-CSRF-Token: $CSRF" -H "X-Upload-Id: $UP" -F "chunk=@$p" $BASE/api/upload/chunk >/dev/null; done
post /api/upload/finish "{\"uploadId\":\"$UP\"}" >/dev/null
log "20 MB upload seconds: $(echo "$(date +%s.%N) - $T0" | bc)"
BIG=$(api $BASE/api/files | python3 -c 'import sys,json,urllib.parse;print(urllib.parse.quote([i["id"] for i in json.load(sys.stdin)["items"] if i["name"]=="big.bin"][0]))')
api -o $DATA/back.bin "$BASE/api/download?id=$BIG"
check "20 MB upload and download match" "$(sha256sum < $DATA/back.bin)" "$(sha256sum < $DATA/big.bin)"

adb shell input keyevent KEYCODE_SLEEP; sleep 20
check "works with screen off" "$(status $BASE/api/files)" 200
adb shell input keyevent KEYCODE_WAKEUP; adb shell wm dismiss-keyguard; sleep 2

kill $GW; sleep 3; check "gateway down gives error" "$(status $BASE/api/files)" 502
start_gateway
for _ in $(seq 1 30); do curl -s 127.0.0.1:9000/gateway/health | grep -q true.*true && break; curl -s 127.0.0.1:9000/gateway/health | grep -q '"deviceOnline":true' && break; sleep 2; done
check "phone reconnects after gateway restart" "$(status $BASE/api/me)" 200
log "info: $(api $BASE/api/info)"

cat > $DATA/shot.js <<'JS'
const { chromium } = require(process.cwd() + '/node_modules/playwright');
(async () => {
  const b = await chromium.launch({ args: ['--host-resolver-rules=MAP 10.0.2.2 127.0.0.1'] });
  const p = await b.newPage({ ignoreHTTPSErrors: true, viewport: { width: 1200, height: 800 } });
  await p.goto('https://10.0.2.2/');
  await p.fill('#username', 'owner'); await p.fill('#password', 'correct-horse-battery');
  await p.click('#loginSubmit'); await p.waitForSelector('.file-card', { timeout: 30000 });
  await p.screenshot({ path: 'tests/out/dashboard.png' });
  await p.click('#moreOpen'); await p.click('[data-menu="about"]'); await p.waitForSelector('#revokeAll');
  await p.screenshot({ path: 'tests/out/status.png' });
  await p.click('[data-close]');
  await p.click('#newFolderTop'); await p.keyboard.type('from-browser'); await p.keyboard.press('Enter');
  await p.waitForTimeout(3000);
  console.log('ui folder', await p.getByText('from-browser').count() > 0 ? 'PASS' : 'FAIL');
  await b.close();
})().catch(e => { console.log('ui FAIL', e.message); process.exit(1); });
JS
cp $DATA/shot.js ./.shot.js; node ./.shot.js >> $OUT/result.txt 2>&1; rm .shot.js

# Stop hosting must take the phone offline.
adb shell am start -n $PKG/.MainActivity >/dev/null; sleep 3; shot connected
tap "Stop hosting"; sleep 5
check "stop hosting goes offline" "$(status $BASE/api/me)" 503

adb logcat -d | grep -A20 'FATAL EXCEPTION' | head -40 >> $OUT/result.txt
log "failed=$FAILED"
exit $FAILED
