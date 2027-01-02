package main

import (
	"crypto/ecdsa"
	"crypto/elliptic"
	"crypto/rand"
	"crypto/sha256"
	"crypto/subtle"
	"crypto/tls"
	"crypto/x509"
	"crypto/x509/pkix"
	"encoding/hex"
	"encoding/json"
	"encoding/pem"
	"fmt"
	"math/big"
	"os"
	"path/filepath"
	"time"
)

// device is the single paired phone. Only a hash of its secret is stored.
type device struct {
	ID         string `json:"id"`
	SecretHash string `json:"secretHash"`
}

func randomHex(n int) string {
	b := make([]byte, n)
	if _, err := rand.Read(b); err != nil {
		panic(err)
	}
	return hex.EncodeToString(b)
}

// The secret has 256 bits of entropy, so a plain SHA-256 is enough to store it.
func hashSecret(secret string) string {
	sum := sha256.Sum256([]byte(secret))
	return hex.EncodeToString(sum[:])
}

func loadDevice(data string) (device, error) {
	var d device
	raw, err := os.ReadFile(filepath.Join(data, "device.json"))
	if err != nil {
		return d, err
	}
	return d, json.Unmarshal(raw, &d)
}

func (d device) matches(id, secret string) bool {
	idOK := subtle.ConstantTimeCompare([]byte(id), []byte(d.ID))
	keyOK := subtle.ConstantTimeCompare([]byte(hashSecret(secret)), []byte(d.SecretHash))
	return d.ID != "" && idOK&keyOK == 1
}

func pair(data, publicHost string, port int) (string, error) {
	fingerprint, err := ensureCertificate(data)
	if err != nil {
		return "", err
	}
	id, secret := randomHex(8), randomHex(32)
	raw, err := json.Marshal(device{ID: id, SecretHash: hashSecret(secret)})
	if err != nil {
		return "", err
	}
	if err := os.WriteFile(filepath.Join(data, "device.json"), raw, 0o600); err != nil {
		return "", err
	}
	return fmt.Sprintf("pocketnode://%s:%d?id=%s&key=%s&fp=%s", publicHost, port, id, secret, fingerprint), nil
}

// ensureCertificate creates the long-lived self-signed tunnel certificate. The phone
// pins its fingerprint, so it does not depend on the short-lived browser certificate.
func ensureCertificate(data string) (string, error) {
	if err := os.MkdirAll(data, 0o700); err != nil {
		return "", err
	}
	certPath, keyPath := filepath.Join(data, "tunnel.crt"), filepath.Join(data, "tunnel.key")
	if _, err := os.Stat(certPath); os.IsNotExist(err) {
		key, err := ecdsa.GenerateKey(elliptic.P256(), rand.Reader)
		if err != nil {
			return "", err
		}
		serial, err := rand.Int(rand.Reader, new(big.Int).Lsh(big.NewInt(1), 120))
		if err != nil {
			return "", err
		}
		template := &x509.Certificate{
			SerialNumber: serial,
			Subject:      pkix.Name{CommonName: "pocketnode-tunnel"},
			NotBefore:    time.Now().Add(-24 * time.Hour),
			NotAfter:     time.Now().AddDate(10, 0, 0),
			KeyUsage:     x509.KeyUsageDigitalSignature,
			ExtKeyUsage:  []x509.ExtKeyUsage{x509.ExtKeyUsageServerAuth},
		}
		der, err := x509.CreateCertificate(rand.Reader, template, template, &key.PublicKey, key)
		if err != nil {
			return "", err
		}
		keyDER, err := x509.MarshalECPrivateKey(key)
		if err != nil {
			return "", err
		}
		if err := os.WriteFile(keyPath, pem.EncodeToMemory(&pem.Block{Type: "EC PRIVATE KEY", Bytes: keyDER}), 0o600); err != nil {
			return "", err
		}
		if err := os.WriteFile(certPath, pem.EncodeToMemory(&pem.Block{Type: "CERTIFICATE", Bytes: der}), 0o644); err != nil {
			return "", err
		}
	}
	cert, err := loadCertificate(data)
	if err != nil {
		return "", err
	}
	sum := sha256.Sum256(cert.Certificate[0])
	return hex.EncodeToString(sum[:]), nil
}

func loadCertificate(data string) (tls.Certificate, error) {
	return tls.LoadX509KeyPair(filepath.Join(data, "tunnel.crt"), filepath.Join(data, "tunnel.key"))
}
