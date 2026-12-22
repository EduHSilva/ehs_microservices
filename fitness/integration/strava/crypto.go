package strava

import (
	"crypto/aes"
	"crypto/cipher"
	"crypto/rand"
	"encoding/base64"
	"errors"
	"fmt"
	"io"
	"strings"
)

const tokenKeyBytes = 32

// TokenCipher encrypts OAuth tokens at rest with AES-256-GCM. The stored value
// is base64(nonce || ciphertext), with a fresh random nonce per encryption.
type TokenCipher struct {
	aead cipher.AEAD
}

// NewTokenCipher parses STRAVA_TOKEN_ENCRYPTION_KEY: base64 of exactly 32 bytes.
func NewTokenCipher(encodedKey string) (*TokenCipher, error) {
	raw := strings.TrimSpace(encodedKey)
	if raw == "" {
		return nil, errors.New("STRAVA_TOKEN_ENCRYPTION_KEY is required")
	}
	key, err := base64.StdEncoding.DecodeString(raw)
	if err != nil {
		key, err = base64.RawStdEncoding.DecodeString(strings.TrimRight(raw, "="))
	}
	if err != nil {
		return nil, errors.New("STRAVA_TOKEN_ENCRYPTION_KEY must be base64 encoded")
	}
	if len(key) != tokenKeyBytes {
		return nil, fmt.Errorf("STRAVA_TOKEN_ENCRYPTION_KEY must decode to %d bytes", tokenKeyBytes)
	}

	block, err := aes.NewCipher(key)
	if err != nil {
		return nil, err
	}
	aead, err := cipher.NewGCM(block)
	if err != nil {
		return nil, err
	}
	return &TokenCipher{aead: aead}, nil
}

func (c *TokenCipher) Encrypt(plaintext string) (string, error) {
	if c == nil || c.aead == nil {
		return "", errors.New("token cipher not initialized")
	}
	nonce := make([]byte, c.aead.NonceSize())
	if _, err := io.ReadFull(rand.Reader, nonce); err != nil {
		return "", err
	}
	sealed := c.aead.Seal(nonce, nonce, []byte(plaintext), nil)
	return base64.StdEncoding.EncodeToString(sealed), nil
}

func (c *TokenCipher) Decrypt(encoded string) (string, error) {
	if c == nil || c.aead == nil {
		return "", errors.New("token cipher not initialized")
	}
	data, err := base64.StdEncoding.DecodeString(strings.TrimSpace(encoded))
	if err != nil {
		return "", errors.New("invalid encrypted token encoding")
	}
	nonceSize := c.aead.NonceSize()
	if len(data) < nonceSize {
		return "", errors.New("invalid encrypted token")
	}
	nonce, ciphertext := data[:nonceSize], data[nonceSize:]
	plain, err := c.aead.Open(nil, nonce, ciphertext, nil)
	if err != nil {
		return "", errors.New("invalid encrypted token")
	}
	return string(plain), nil
}
