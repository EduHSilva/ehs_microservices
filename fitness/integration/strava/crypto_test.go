package strava

import (
	"bytes"
	"encoding/base64"
	"strings"
	"testing"
)

func testEncodedKey(fill byte) string {
	return base64.StdEncoding.EncodeToString(bytes.Repeat([]byte{fill}, 32))
}

func TestTokenCipherRoundTrip(t *testing.T) {
	cipher, err := NewTokenCipher(testEncodedKey(1))
	if err != nil {
		t.Fatalf("NewTokenCipher: %v", err)
	}

	first, err := cipher.Encrypt("secret-access-token")
	if err != nil {
		t.Fatalf("Encrypt: %v", err)
	}
	second, err := cipher.Encrypt("secret-access-token")
	if err != nil {
		t.Fatalf("Encrypt second: %v", err)
	}
	if first == second {
		t.Fatal("expected a fresh random nonce per encryption")
	}
	if strings.Contains(first, "secret-access-token") {
		t.Fatal("ciphertext must not contain plaintext")
	}

	plain, err := cipher.Decrypt(first)
	if err != nil {
		t.Fatalf("Decrypt: %v", err)
	}
	if plain != "secret-access-token" {
		t.Fatalf("decrypted %q", plain)
	}
}

func TestTokenCipherRejectsTamperedCiphertext(t *testing.T) {
	cipher, err := NewTokenCipher(testEncodedKey(2))
	if err != nil {
		t.Fatalf("NewTokenCipher: %v", err)
	}
	encrypted, err := cipher.Encrypt("token")
	if err != nil {
		t.Fatalf("Encrypt: %v", err)
	}
	raw, err := base64.StdEncoding.DecodeString(encrypted)
	if err != nil {
		t.Fatalf("decode: %v", err)
	}
	raw[len(raw)-1] ^= 0xff
	tampered := base64.StdEncoding.EncodeToString(raw)
	if _, err := cipher.Decrypt(tampered); err == nil {
		t.Fatal("expected tampered ciphertext to fail")
	}
}

func TestTokenCipherRejectsWrongKey(t *testing.T) {
	first, _ := NewTokenCipher(testEncodedKey(3))
	second, _ := NewTokenCipher(testEncodedKey(4))
	encrypted, err := first.Encrypt("token")
	if err != nil {
		t.Fatalf("Encrypt: %v", err)
	}
	if _, err := second.Decrypt(encrypted); err == nil {
		t.Fatal("expected decryption with another key to fail")
	}
}

func TestNewTokenCipherValidatesKey(t *testing.T) {
	cases := map[string]string{
		"empty":          "",
		"not base64":     "not-base64!!!",
		"wrong length":   base64.StdEncoding.EncodeToString(bytes.Repeat([]byte{1}, 16)),
		"too short text": "abc",
	}
	for name, value := range cases {
		if _, err := NewTokenCipher(value); err == nil {
			t.Errorf("%s: expected error", name)
		}
	}

	rawKey := base64.RawStdEncoding.EncodeToString(bytes.Repeat([]byte{9}, 32))
	if _, err := NewTokenCipher(rawKey); err != nil {
		t.Fatalf("unpadded base64 key should be accepted: %v", err)
	}
}

func TestTokenCipherDecryptRejectsGarbage(t *testing.T) {
	cipher, err := NewTokenCipher(testEncodedKey(5))
	if err != nil {
		t.Fatalf("NewTokenCipher: %v", err)
	}
	if _, err := cipher.Decrypt("not-base64"); err == nil {
		t.Error("expected invalid encoding error")
	}
	if _, err := cipher.Decrypt(base64.StdEncoding.EncodeToString([]byte("short"))); err == nil {
		t.Error("expected short payload error")
	}
	var nilCipher *TokenCipher
	if _, err := nilCipher.Encrypt("x"); err == nil {
		t.Error("expected nil cipher Encrypt error")
	}
	if _, err := nilCipher.Decrypt("x"); err == nil {
		t.Error("expected nil cipher Decrypt error")
	}
}
