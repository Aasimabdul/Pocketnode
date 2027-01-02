package main

// Tunnel protocol PNT1, one line each way inside TLS:
//   phone -> "PNT1 CONTROL <id> <secret>"          gateway -> "OK"
//   gateway -> "PING" (phone answers "PONG") or "OPEN <conn>"
//   phone -> "PNT1 DATA <id> <secret> <conn>"      gateway -> "OK", then raw HTTP/1.1

import (
	"context"
	"errors"
	"log"
	"net"
	"strings"
	"sync"
	"time"
)

var (
	pingEvery   = 20 * time.Second
	readTimeout = 50 * time.Second
	openTimeout = 15 * time.Second
)

const maxDataConns = 48

var errOffline = errors.New("phone is offline")

type control struct {
	conn    net.Conn
	id      string
	secret  string // kept in memory only, to mark proxied requests
	since   time.Time
	writeMu sync.Mutex
	done    chan struct{}
}

func (c *control) send(line string) error {
	c.writeMu.Lock()
	defer c.writeMu.Unlock()
	_ = c.conn.SetWriteDeadline(time.Now().Add(10 * time.Second))
	_, err := c.conn.Write([]byte(line + "\n"))
	return err
}

type hub struct {
	data     string
	mu       sync.Mutex
	control  *control
	pending  map[string]chan net.Conn
	lastSeen time.Time
	slots    chan struct{}
	limiter  *limiter
}

func newHub(data string) *hub {
	return &hub{
		data:    data,
		pending: map[string]chan net.Conn{},
		slots:   make(chan struct{}, maxDataConns),
		limiter: newLimiter(10, time.Minute),
	}
}

func (h *hub) accept(l net.Listener) {
	for {
		conn, err := l.Accept()
		if err != nil {
			if errors.Is(err, net.ErrClosed) {
				return
			}
			time.Sleep(200 * time.Millisecond)
			continue
		}
		go h.handle(conn)
	}
}

// readLine reads byte by byte so nothing after the newline is consumed.
func readLine(conn net.Conn) (string, error) {
	var b strings.Builder
	one := make([]byte, 1)
	for b.Len() < 512 {
		if _, err := conn.Read(one); err != nil {
			return "", err
		}
		if one[0] == '\n' {
			return strings.TrimSuffix(b.String(), "\r"), nil
		}
		b.WriteByte(one[0])
	}
	return "", errors.New("line too long")
}

func (h *hub) handle(conn net.Conn) {
	ip, _, _ := net.SplitHostPort(conn.RemoteAddr().String())
	if h.limiter.blocked(ip) {
		conn.Close()
		return
	}
	_ = conn.SetDeadline(time.Now().Add(10 * time.Second))
	line, err := readLine(conn)
	if err != nil {
		conn.Close()
		return
	}
	f := strings.Fields(line)
	d, derr := loadDevice(h.data)
	if len(f) < 4 || f[0] != "PNT1" || derr != nil || !d.matches(f[2], f[3]) {
		h.limiter.hit(ip)
		log.Printf("tunnel: rejected connection from %s", ip)
		_, _ = conn.Write([]byte("ERR unauthorized\n"))
		conn.Close()
		return
	}
	switch {
	case f[1] == "CONTROL" && len(f) == 4:
		h.runControl(&control{conn: conn, id: f[2], secret: f[3], since: time.Now(), done: make(chan struct{})}, ip)
	case f[1] == "DATA" && len(f) == 5:
		h.mu.Lock()
		ch := h.pending[f[4]]
		delete(h.pending, f[4])
		h.mu.Unlock()
		if ch == nil {
			conn.Close()
			return
		}
		if _, err := conn.Write([]byte("OK\n")); err != nil {
			conn.Close()
			return
		}
		_ = conn.SetDeadline(time.Time{})
		ch <- conn
	default:
		conn.Close()
	}
}

func (h *hub) runControl(c *control, ip string) {
	_ = c.conn.SetDeadline(time.Time{})
	if err := c.send("OK"); err != nil {
		c.conn.Close()
		return
	}
	h.mu.Lock()
	if h.control != nil {
		h.control.conn.Close()
	}
	h.control = c
	h.lastSeen = time.Now()
	h.mu.Unlock()
	log.Printf("tunnel: phone %s connected from %s", c.id, ip)

	go func() {
		ticker := time.NewTicker(pingEvery)
		defer ticker.Stop()
		for {
			select {
			case <-c.done:
				return
			case <-ticker.C:
				// A new pairing revokes the connected device.
				if d, err := loadDevice(h.data); err != nil || d.ID != c.id {
					c.conn.Close()
					return
				}
				if c.send("PING") != nil {
					c.conn.Close()
					return
				}
			}
		}
	}()
	for {
		_ = c.conn.SetReadDeadline(time.Now().Add(readTimeout))
		if _, err := readLine(c.conn); err != nil {
			break
		}
		h.mu.Lock()
		h.lastSeen = time.Now()
		h.mu.Unlock()
	}
	close(c.done)
	c.conn.Close()
	h.mu.Lock()
	if h.control == c {
		h.control = nil
	}
	h.mu.Unlock()
	log.Printf("tunnel: phone %s disconnected", c.id)
}

func (h *hub) current() *control {
	h.mu.Lock()
	defer h.mu.Unlock()
	return h.control
}

type slotConn struct {
	net.Conn
	once    sync.Once
	release func()
}

func (s *slotConn) Close() error {
	s.once.Do(s.release)
	return s.Conn.Close()
}

// dial asks the phone for a fresh data connection.
func (h *hub) dial(ctx context.Context) (net.Conn, error) {
	c := h.current()
	if c == nil {
		return nil, errOffline
	}
	timer := time.NewTimer(openTimeout)
	defer timer.Stop()
	select {
	case h.slots <- struct{}{}:
	case <-timer.C:
		return nil, errors.New("too many transfers")
	case <-ctx.Done():
		return nil, ctx.Err()
	}
	release := func() { <-h.slots }

	id := randomHex(12)
	ch := make(chan net.Conn, 1)
	h.mu.Lock()
	h.pending[id] = ch
	h.mu.Unlock()
	abandon := func(err error) (net.Conn, error) {
		h.mu.Lock()
		delete(h.pending, id)
		h.mu.Unlock()
		select {
		case late := <-ch:
			late.Close()
		default:
		}
		release()
		return nil, err
	}
	if err := c.send("OPEN " + id); err != nil {
		return abandon(errOffline)
	}
	select {
	case conn := <-ch:
		return &slotConn{Conn: conn, release: release}, nil
	case <-c.done:
		return abandon(errOffline)
	case <-timer.C:
		return abandon(errors.New("phone did not answer"))
	case <-ctx.Done():
		return abandon(ctx.Err())
	}
}
