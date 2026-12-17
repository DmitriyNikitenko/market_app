package handler

import (
	"crypto/hmac"
	"crypto/sha256"
	"encoding/base64"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"testing"
	"time"

	"github.com/gin-gonic/gin"
)

func makeTestJWT(secret string, role string, exp int64) string {
	header, _ := json.Marshal(map[string]string{"alg": "HS256", "typ": "JWT"})
	payload, _ := json.Marshal(map[string]any{"user_id": 1, "role": role, "exp": exp})

	hEnc := base64.RawURLEncoding.EncodeToString(header)
	pEnc := base64.RawURLEncoding.EncodeToString(payload)
	signingInput := hEnc + "." + pEnc

	mac := hmac.New(sha256.New, []byte(secret))
	mac.Write([]byte(signingInput))
	sEnc := base64.RawURLEncoding.EncodeToString(mac.Sum(nil))
	return signingInput + "." + sEnc
}

func TestRequireJWTRoles(t *testing.T) {
	const secret = "test-secret-key"
	gin.SetMode(gin.TestMode)
	r := gin.New()
	r.POST("/menu", RequireJWTRoles(secret, "OWNER", "ADMIN", "STAFF"), func(c *gin.Context) {
		c.Status(http.StatusOK)
	})

	wNoAuth := httptest.NewRecorder()
	r.ServeHTTP(wNoAuth, httptest.NewRequest(http.MethodPost, "/menu", nil))
	if wNoAuth.Code != http.StatusUnauthorized {
		t.Errorf("expected 401 without token, got %d", wNoAuth.Code)
	}

	badToken := makeTestJWT("wrong-secret", "ADMIN", time.Now().Add(time.Hour).Unix())
	reqBadSig := httptest.NewRequest(http.MethodPost, "/menu", nil)
	reqBadSig.Header.Set("Authorization", "Bearer "+badToken)
	wBadSig := httptest.NewRecorder()
	r.ServeHTTP(wBadSig, reqBadSig)
	if wBadSig.Code != http.StatusUnauthorized {
		t.Errorf("expected 401 for invalid signature, got %d", wBadSig.Code)
	}

	userToken := makeTestJWT(secret, "USER", time.Now().Add(time.Hour).Unix())
	reqUser := httptest.NewRequest(http.MethodPost, "/menu", nil)
	reqUser.Header.Set("Authorization", "Bearer "+userToken)
	wUser := httptest.NewRecorder()
	r.ServeHTTP(wUser, reqUser)
	if wUser.Code != http.StatusForbidden {
		t.Errorf("expected 403 for USER role, got %d", wUser.Code)
	}

	staffToken := makeTestJWT(secret, "STAFF", time.Now().Add(time.Hour).Unix())
	reqStaff := httptest.NewRequest(http.MethodPost, "/menu", nil)
	reqStaff.Header.Set("Authorization", "Bearer "+staffToken)
	wStaff := httptest.NewRecorder()
	r.ServeHTTP(wStaff, reqStaff)
	if wStaff.Code != http.StatusOK {
		t.Errorf("expected 200 for STAFF role, got %d", wStaff.Code)
	}
}
