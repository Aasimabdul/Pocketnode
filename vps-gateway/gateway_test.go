package main

import (
	"crypto/tls"
	"io"
	"net"
	"net/http"
	"net/http/httptest"
	"net/url"
	"strings"
	"testing"
	"time"
)

// fakePhone speaks the tunnel protocol and pipes data connections to a local server.
func fakePhone(t *testing.T, tunnel, local, id, key string) net.Conn {
	dial := func(hello string) (net.Conn, error) {
		c, err := tls.Dial("tcp", tunnel, &tls.Config{InsecureSkipVerify: true})
		if err != nil {
			return nil, err
		}
		if _, err := c.Write([]byte(hello + "\n")); err != nil {
			return nil, err
		}
		line, err := readLine(c)
		if err != nil || line != "OK" {
			c.Close()
			return nil, io.ErrUnexpectedEOF
		}
		return c, nil
	}
	ctl, err := dial("PNT1 CONTROL " + id + " " + key)
	if err != nil {
		t.Fatal("control:", err)
	}
	go func() {
		for {
			line, err := readLine(ctl)
			if err != nil {
				return
			}
			if conn, ok := strings.CutPrefix(line, "OPEN "); ok {
				go func() {
					data, err := dial("PNT1 DATA " + id + " " + key + " " + conn)
					if err != nil {
						return
					}
					up, err := net.Dial("tcp", local)
					if err != nil {
						data.Close()
						return
					}
					go func() { _, _ = io.Copy(up, data); up.Close() }()
					_, _ = io.Copy(data, up)
					data.Close()
				}()
			}
		}
	}()
	return ctl
}

func setup(t *testing.T) (web *httptest.Server, tunnel, id, key string, h *hub) {
	data := t.TempDir()
	code, err := pair(data, "203.0.113.5", 8443)
	if err != nil {
		t.Fatal(err)
	}
	u, err := url.Parse(code)
	if err != nil {
		t.Fatal(err)
	}
	cert, err := loadCertificate(data)
	if err != nil {
		t.Fatal(err)
	}
	l, err := tls.Listen("tcp", "127.0.0.1:0", &tls.Config{Certificates: []tls.Certificate{cert}})
	if err != nil {
		t.Fatal(err)
	}
	h = newHub(data)
	go h.accept(l)
	web = httptest.NewServer(newGateway(h, ""))
	t.Cleanup(func() { web.Close(); l.Close() })
	return web, l.Addr().String(), u.Query().Get("id"), u.Query().Get("key"), h
}

func waitOnline(t *testing.T, h *hub) {
	for i := 0; i < 100 && h.current() == nil; i++ {
		time.Sleep(10 * time.Millisecond)
	}
	if h.current() == nil {
		t.Fatal("phone never came online")
	}
}

func get(t *testing.T, req *http.Request) (*http.Response, string) {
	res, err := http.DefaultClient.Do(req)
	if err != nil {
		t.Fatal(err)
	}
	defer res.Body.Close()
	body, _ := io.ReadAll(res.Body)
	return res, string(body)
}

func TestOfflinePhone(t *testing.T) {
	web, _, _, _, _ := setup(t)
	req, _ := http.NewRequest("GET", web.URL+"/api/me", nil)
	res, body := get(t, req)
	if res.StatusCode != 503 || !strings.Contains(body, "offline") {
		t.Fatal(res.StatusCode, body)
	}
}

func TestProxiesThroughPhone(t *testing.T) {
	web, tunnel, id, key, h := setup(t)
	phone := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.Header.Get(tunnelHeader) != key {
			http.Error(w, "spoofed", 403)
			return
		}
		if r.URL.Path == "/file" {
			http.ServeContent(w, r, "a.bin", time.Time{}, strings.NewReader("0123456789"))
			return
		}
		body, _ := io.ReadAll(r.Body)
		w.Header().Set("X-Seen-Ip", r.Header.Get("X-Real-Ip"))
		_, _ = w.Write(append([]byte(r.Method+":"), body...))
	}))
	defer phone.Close()
	defer fakePhone(t, tunnel, phone.Listener.Addr().String(), id, key).Close()
	waitOnline(t, h)

	req, _ := http.NewRequest("GET", web.URL+"/file", nil)
	req.Header.Set("Range", "bytes=2-5")
	req.Header.Set(tunnelHeader, "attacker")
	res, body := get(t, req)
	if res.StatusCode != 206 || body != "2345" {
		t.Fatal("range", res.StatusCode, body)
	}
	big := strings.Repeat("x", 3<<20)
	for i := 0; i < 5; i++ {
		req, _ = http.NewRequest("POST", web.URL+"/echo", strings.NewReader(big))
		req.Header.Set("X-Real-Ip", "198.51.100.7")
		res, body = get(t, req)
		if res.StatusCode != 200 || body != "POST:"+big || res.Header.Get("X-Seen-Ip") != "198.51.100.7" {
			t.Fatal("post", res.StatusCode, len(body))
		}
	}
}

func TestRejectsWrongSecretAndRateLimits(t *testing.T) {
	_, tunnel, id, _, h := setup(t)
	for i := 0; i < 10; i++ {
		c, err := tls.Dial("tcp", tunnel, &tls.Config{InsecureSkipVerify: true})
		if err != nil {
			t.Fatal(err)
		}
		_, _ = c.Write([]byte("PNT1 CONTROL " + id + " wrong\n"))
		line, _ := readLine(c)
		c.Close()
		if !strings.HasPrefix(line, "ERR") {
			t.Fatal("accepted", line)
		}
	}
	if !h.limiter.blocked("127.0.0.1") || h.current() != nil {
		t.Fatal("expected block")
	}
}
