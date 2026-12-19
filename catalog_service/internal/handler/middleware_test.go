package handler

import (
	"net/http"
	"net/http/httptest"
	"testing"

	"github.com/gin-gonic/gin"
)

func TestRequireRoles(t *testing.T) {
	gin.SetMode(gin.TestMode)
	r := gin.New()
	r.POST("/menu", RequireRoles("OWNER", "ADMIN", "STAFF"), func(c *gin.Context) {
		c.Status(http.StatusOK)
	})

	tests := []struct {
		name       string
		roleHeader string
		setHeader  bool
		wantStatus int
	}{
		{name: "missing header returns 401", setHeader: false, wantStatus: http.StatusUnauthorized},
		{name: "blank header returns 401", roleHeader: "   ", setHeader: true, wantStatus: http.StatusUnauthorized},
		{name: "USER role returns 403", roleHeader: "USER", setHeader: true, wantStatus: http.StatusForbidden},
		{name: "lowercase staff role returns 200", roleHeader: "staff", setHeader: true, wantStatus: http.StatusOK},
		{name: "ADMIN role returns 200", roleHeader: "ADMIN", setHeader: true, wantStatus: http.StatusOK},
		{name: "OWNER role returns 200", roleHeader: "OWNER", setHeader: true, wantStatus: http.StatusOK},
	}

	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			req := httptest.NewRequest(http.MethodPost, "/menu", nil)
			if tt.setHeader {
				req.Header.Set("X-User-Role", tt.roleHeader)
			}
			w := httptest.NewRecorder()
			r.ServeHTTP(w, req)

			if w.Code != tt.wantStatus {
				t.Errorf("expected %d, got %d", tt.wantStatus, w.Code)
			}
		})
	}
}
