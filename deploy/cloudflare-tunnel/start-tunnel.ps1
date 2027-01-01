param(
    [ValidateSet("named", "quick")]
    [string]$Mode = "named",
    [string]$PhoneUrl = ""
)

if (-not (Get-Command cloudflared -ErrorAction SilentlyContinue)) {
    Write-Error "cloudflared is not installed. Install via: winget install --id Cloudflare.cloudflared"
    exit 1
}

if ($Mode -eq "named") {
    $token = $env:CLOUDFLARE_TUNNEL_TOKEN
    if (-not $token -and (Test-Path ".env")) {
        Get-Content ".env" | ForEach-Object {
            if ($_ -match "^CLOUDFLARE_TUNNEL_TOKEN=(.+)$") { $token = $Matches[1].Trim() }
        }
    }
    if (-not $token -or $token.StartsWith("replace-")) {
        Write-Error "Set CLOUDFLARE_TUNNEL_TOKEN or copy .env.example to .env with your real tunnel token."
        exit 1
    }
    Write-Host "Starting PocketNode named Cloudflare Tunnel..."
    & cloudflared tunnel --no-autoupdate run --token $token
} else {
    if (-not $PhoneUrl) {
        Write-Error "Usage: .\start-tunnel.ps1 -Mode quick -PhoneUrl http://PHONE_LAN_IP:8080"
        exit 1
    }
    Write-Host "Starting temporary Cloudflare Quick Tunnel for $PhoneUrl"
    Write-Host "Copy the generated https://*.trycloudflare.com URL into PocketNode -> Global HTTPS Access, save, and restart hosting."
    & cloudflared tunnel --no-autoupdate --url $PhoneUrl
}
