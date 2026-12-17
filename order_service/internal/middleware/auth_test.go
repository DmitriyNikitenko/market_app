package middleware

import (
	"net/http"
	"net/http/httptest"
	"testing"

	"github.com/gin-gonic/gin"
)

func TestAuthMiddleware(t *testing.T) {
	gin.SetMode(gin.TestMode)
	r := gin.New()
	r.Use(AuthMiddleware())
	r.GET("/test", func(c *gin.Context) {
		val, exists := c.Get("userID")
		if !exists || val.(int64) != 42 {
			c.Status(http.StatusInternalServerError)
			return
		}
		c.Status(http.StatusOK)
	})

	wMissing := httptest.NewRecorder()
	r.ServeHTTP(wMissing, httptest.NewRequest(http.MethodGet, "/test", nil))
	if wMissing.Code != http.StatusUnauthorized {
		t.Errorf("expected 401 when header is missing, got %d", wMissing.Code)
	}

	reqInvalid := httptest.NewRequest(http.MethodGet, "/test", nil)
	reqInvalid.Header.Set("X-User-Id", "not-a-number")
	wInvalid := httptest.NewRecorder()
	r.ServeHTTP(wInvalid, reqInvalid)
	if wInvalid.Code != http.StatusUnauthorized {
		t.Errorf("expected 401 when header is invalid, got %d", wInvalid.Code)
	}

	reqValid := httptest.NewRequest(http.MethodGet, "/test", nil)
	reqValid.Header.Set("X-User-Id", "42")
	wValid := httptest.NewRecorder()
	r.ServeHTTP(wValid, reqValid)
	if wValid.Code != http.StatusOK {
		t.Errorf("expected 200 for valid header, got %d", wValid.Code)
	}
}
