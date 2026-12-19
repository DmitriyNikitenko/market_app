package handler

import (
	"catalog_service/internal/pkg"
	"net/http"
	"strings"
	"time"

	"github.com/gin-gonic/gin"
	"go.uber.org/zap"
)

func LoggerMiddleware(log *pkg.Logger) gin.HandlerFunc {
	return func(c *gin.Context) {
		start := time.Now()

		ctx := pkg.ToContext(c.Request.Context(), log)
		c.Request = c.Request.WithContext(ctx)

		c.Next()

		duration := time.Since(start)
		log.Info("HTTP Request",
			zap.String("method", c.Request.Method),
			zap.String("path", c.Request.URL.Path),
			zap.Int("status", c.Writer.Status()),
			zap.Duration("duration", duration),
		)
	}
}

func RequireRoles(allowedRoles ...string) gin.HandlerFunc {
	allowed := make(map[string]struct{}, len(allowedRoles))
	for _, r := range allowedRoles {
		allowed[strings.ToUpper(strings.TrimSpace(r))] = struct{}{}
	}

	return func(c *gin.Context) {
		role := strings.ToUpper(strings.TrimSpace(c.GetHeader("X-User-Role")))
		if role == "" {
			c.AbortWithStatusJSON(http.StatusUnauthorized, gin.H{
				"error":   "missing X-User-Role header",
				"details": "Требуется заголовок X-User-Role",
			})
			return
		}

		if _, ok := allowed[role]; !ok {
			c.AbortWithStatusJSON(http.StatusForbidden, gin.H{
				"error":   "insufficient permissions",
				"details": "Недостаточно прав: доступ разрешён только ролям OWNER, ADMIN и STAFF",
			})
			return
		}

		c.Set("userRole", role)
		c.Next()
	}
}
