package main

import (
	"context"
	"encoding/json"
	"errors"
	"io"
	"log"
	"net"
	"net/http"
	"net/http/httputil"
	"strings"
	"sync"
	"sync/atomic"
	"time"
)

const tunnelHeader = "X-Pn-Tunnel"

// limiter blocks a key after max hits inside a fixed window.
type limiter struct {
	mu     sync.Mutex
	max    int
	window time.Duration
	hits   map[string]*bucket
}

type bucket struct {
	count int
	reset time.Time
}

func newLimiter(max int, window time.Duration) *limiter {
	return &limiter{max: max, window: window, hits: map[string]*bucket{}}
}

func (l *limiter) get(key string) *bucket {
	now := time.Now()
	if len(l.hits) > 4096 {
		for k, b := range l.hits {
			if now.After(b.reset) {
				delete(l.hits, k)
			}
		}
	}
	b := l.hits[key]
	if b == nil || now.After(b.reset) {
		b = &bucket{reset: now.Add(l.window)}
		l.hits[key] = b
	}
	return b
}

func (l *limiter) hit(key string) {
	l.mu.Lock()
	defer l.mu.Unlock()
	l.get(key).count++
}

func (l *limiter) blocked(key string) bool {
	l.mu.Lock()
	defer l.mu.Unlock()
	return l.get(key).count >= l.max
}

type gateway struct {
	hub        *hub
	publicHost string
	pooled     *httputil.ReverseProxy
	single     *httputil.ReverseProxy
	logins     *limiter
	started    time.Time
	requests   atomic.Int64
}

func newGateway(h *hub, publicHost string) *gateway {
	g := &gateway{hub: h, publicHost: publicHost, logins: newLimiter(15, time.Minute), started: time.Now()}
	// Only bodiless requests reuse tunnel connections: a stale one can be retried safely.
	g.pooled = g.proxy(false)
	g.single = g.proxy(true)
	return g
}

func (g *gateway) proxy(oneShot bool) *httputil.ReverseProxy {
	return &httputil.ReverseProxy{
		Rewrite: func(pr *httputil.ProxyRequest) {
			pr.Out.URL.Scheme = "http"
			pr.Out.URL.Host = "phone"
			pr.Out.Host = pr.In.Host
			pr.Out.Header.Del(tunnelHeader)
			pr.Out.Header.Set("X-Real-Ip", clientIP(pr.In))
			if c := g.hub.current(); c != nil {
				pr.Out.Header.Set(tunnelHeader, c.secret)
			}
		},
		Transport: &http.Transport{
			DialContext: func(ctx context.Context, _, _ string) (net.Conn, error) {
				return g.hub.dial(ctx)
			},
			DisableKeepAlives:     oneShot,
			DisableCompression:    true,
			MaxIdleConns:          8,
			MaxIdleConnsPerHost:   8,
			IdleConnTimeout:       15 * time.Second, // the phone gives up after 30s
			ResponseHeaderTimeout: 10 * time.Minute, // saving a large upload takes a while
		},
		FlushInterval: 100 * time.Millisecond,
		ErrorHandler:  offline,
		ErrorLog:      log.New(io.Discard, "", 0),
	}
}

func offline(w http.ResponseWriter, r *http.Request, err error) {
	if errors.Is(err, context.Canceled) {
		return
	}
	log.Printf("proxy: %s %s: %v", r.Method, r.URL.Path, err)
	w.Header().Set("Cache-Control", "no-store")
	w.Header().Set("Retry-After", "10")
	if strings.HasPrefix(r.URL.Path, "/api/") {
		writeJSON(w, http.StatusServiceUnavailable, map[string]any{"error": "Phone is offline. Check that PocketNode is running."})
		return
	}
	w.Header().Set("Content-Type", "text/html; charset=utf-8")
	w.WriteHeader(http.StatusServiceUnavailable)
	_, _ = io.WriteString(w, `<!doctype html><meta name="viewport" content="width=device-width,initial-scale=1"><meta http-equiv="refresh" content="10"><title>PocketNode offline</title><body style="font:16px system-ui;background:#0b1020;color:#edf3ff;padding:10vh 24px;text-align:center"><h1>Phone is offline</h1><p>The VPS is working, but your phone is not connected. Start hosting in PocketNode. This page retries on its own.</p>`)
}

func writeJSON(w http.ResponseWriter, status int, body any) {
	w.Header().Set("Content-Type", "application/json; charset=utf-8")
	w.Header().Set("Cache-Control", "no-store")
	w.WriteHeader(status)
	_ = json.NewEncoder(w).Encode(body)
}

// clientIP trusts X-Real-IP only from the local Nginx.
func clientIP(r *http.Request) string {
	host, _, _ := net.SplitHostPort(r.RemoteAddr)
	if ip := net.ParseIP(host); ip != nil && ip.IsLoopback() {
		if real := net.ParseIP(r.Header.Get("X-Real-Ip")); real != nil {
			return real.String()
		}
	}
	return host
}

type statusWriter struct {
	http.ResponseWriter
	status int
}

func (s *statusWriter) WriteHeader(code int) {
	s.status = code
	s.ResponseWriter.WriteHeader(code)
}

func (s *statusWriter) Unwrap() http.ResponseWriter { return s.ResponseWriter }

func (g *gateway) ServeHTTP(w http.ResponseWriter, r *http.Request) {
	if r.URL.Path == "/gateway/health" {
		writeJSON(w, http.StatusOK, map[string]any{"ok": true, "deviceOnline": g.hub.current() != nil})
		return
	}
	if g.publicHost != "" && r.Host != g.publicHost && r.Host != g.publicHost+":443" {
		http.Error(w, "unknown host", http.StatusMisdirectedRequest)
		return
	}
	ip := clientIP(r)
	if r.Method == http.MethodPost && r.URL.Path == "/api/login" {
		if g.logins.blocked(ip) {
			writeJSON(w, http.StatusTooManyRequests, map[string]any{"error": "Too many attempts; wait a minute"})
			return
		}
		g.logins.hit(ip)
	}
	g.requests.Add(1)
	start := time.Now()
	sw := &statusWriter{ResponseWriter: w, status: http.StatusOK}
	proxy := g.single
	if r.Method == http.MethodGet || r.Method == http.MethodHead {
		proxy = g.pooled
	}
	defer func() {
		// The query string is left out: it holds file names.
		log.Printf("%s %s %s %d %s", ip, r.Method, r.URL.Path, sw.status, time.Since(start).Round(time.Millisecond))
	}()
	proxy.ServeHTTP(sw, r)
}

func (g *gateway) admin() http.Handler {
	mux := http.NewServeMux()
	mux.HandleFunc("/status", func(w http.ResponseWriter, r *http.Request) {
		out := map[string]any{
			"uptimeSeconds": int(time.Since(g.started).Seconds()),
			"requests":      g.requests.Load(),
			"activeTunnels": len(g.hub.slots),
			"deviceOnline":  false,
		}
		g.hub.mu.Lock()
		if c := g.hub.control; c != nil {
			out["deviceOnline"] = true
			out["deviceId"] = c.id
			out["connectedSince"] = c.since.Format(time.RFC3339)
		}
		if !g.hub.lastSeen.IsZero() {
			out["lastSeen"] = g.hub.lastSeen.Format(time.RFC3339)
		}
		g.hub.mu.Unlock()
		writeJSON(w, http.StatusOK, out)
	})
	return mux
}
