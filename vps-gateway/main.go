// Command pocketnode-gateway is the VPS side of PocketNode Global. The phone dials
// out to the tunnel port; browser requests (terminated by Nginx) are carried back
// over those connections. It uses only the Go standard library.
package main

import (
	"crypto/tls"
	"encoding/json"
	"flag"
	"fmt"
	"log"
	"net"
	"net/http"
	"os"
	"time"
)

func main() {
	if len(os.Args) < 2 {
		fmt.Fprintln(os.Stderr, "usage: pocketnode-gateway <init|pair|serve|status> [flags]")
		os.Exit(2)
	}
	cmd := os.Args[1]
	fs := flag.NewFlagSet(cmd, flag.ExitOnError)
	data := fs.String("data", "/var/lib/pocketnode-gateway", "state directory")
	publicHost := fs.String("public-host", "", "public IPv4 of this VPS")
	tunnelPort := fs.Int("tunnel-port", 8443, "public tunnel port")
	httpAddr := fs.String("http", "127.0.0.1:9000", "address Nginx proxies to")
	adminAddr := fs.String("admin", "127.0.0.1:9001", "local status address")
	_ = fs.Parse(os.Args[2:])

	switch cmd {
	case "init":
		fp, err := ensureCertificate(*data)
		check(err)
		fmt.Println("Tunnel certificate fingerprint (SHA-256):", fp)
	case "pair":
		if *publicHost == "" {
			log.Fatal("pair needs -public-host <VPS IP>")
		}
		code, err := pair(*data, *publicHost, *tunnelPort)
		check(err)
		fmt.Println("Paste this pairing code into PocketNode on the phone (keep it secret):")
		fmt.Println()
		fmt.Println(code)
		fmt.Println()
		fmt.Println("Pairing again replaces this code and disconnects the old device.")
	case "status":
		res, err := (&http.Client{Timeout: 5 * time.Second}).Get("http://" + *adminAddr + "/status")
		check(err)
		defer res.Body.Close()
		var out map[string]any
		check(json.NewDecoder(res.Body).Decode(&out))
		b, _ := json.MarshalIndent(out, "", "  ")
		fmt.Println(string(b))
	case "serve":
		serve(*data, *publicHost, *tunnelPort, *httpAddr, *adminAddr)
	default:
		log.Fatalf("unknown command %q", cmd)
	}
}

func serve(data, publicHost string, tunnelPort int, httpAddr, adminAddr string) {
	cert, err := loadCertificate(data)
	check(err)
	listener, err := tls.Listen("tcp", fmt.Sprintf(":%d", tunnelPort), &tls.Config{
		Certificates: []tls.Certificate{cert},
		MinVersion:   tls.VersionTLS12,
	})
	check(err)
	hub := newHub(data)
	go hub.accept(listener)

	gateway := newGateway(hub, publicHost)
	go func() {
		check(server(adminAddr, gateway.admin()).ListenAndServe())
	}()
	if host, _, err := net.SplitHostPort(httpAddr); err != nil || !net.ParseIP(host).IsLoopback() {
		log.Fatal("-http must be a loopback address; Nginx provides public HTTPS")
	}
	log.Printf("tunnel listening on :%d, web on %s", tunnelPort, httpAddr)
	check(server(httpAddr, gateway).ListenAndServe())
}

// server has no write timeout on purpose: downloads and media streams can run for hours.
func server(addr string, handler http.Handler) *http.Server {
	return &http.Server{
		Addr:              addr,
		Handler:           handler,
		ReadHeaderTimeout: 15 * time.Second,
		IdleTimeout:       90 * time.Second,
		MaxHeaderBytes:    32 << 10,
	}
}

func check(err error) {
	if err != nil {
		log.Fatal(err)
	}
}
