package handler

import (
	"catalog_service/internal/pkg"
	"crypto/hmac"
	"crypto/sha256"
	"encoding/base64"
	"encoding/json"
	"errors"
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

type jwtHeader struct {
	Alg string `json:"alg"`
	Typ string `json:"typ"`
}

type jwtClaims struct {
	Sub    any    `json:"sub"`
	UserID any    `json:"user_id"`
	Role   string `json:"role"`
	Exp    int64  `json:"exp"`
}

func RequireJWTRoles(jwtSecret string, allowedRoles ...string) gin.HandlerFunc {
	allowed := make(map[string]struct{}, len(allowedRoles))
	for _, r := range allowedRoles {
		allowed[strings.ToUpper(strings.TrimSpace(r))] = struct{}{}
	}

	return func(c *gin.Context) {
		if strings.TrimSpace(jwtSecret) == "" {
			c.AbortWithStatusJSON(http.StatusInternalServerError, gin.H{
				"error":   "jwt secret is not configured",
				"details": "На сервере каталога не настроен JWT_SECRET",
			})
			return
		}

		authHeader := strings.TrimSpace(c.GetHeader("Authorization"))
		if authHeader == "" || !strings.HasPrefix(strings.ToLower(authHeader), "bearer ") {
			c.AbortWithStatusJSON(http.StatusUnauthorized, gin.H{
				"error":   "missing or invalid Authorization header",
				"details": "Требуется заголовок Authorization: Bearer <token>",
			})
			return
		}

		tokenStr := strings.TrimSpace(authHeader[len("Bearer "):])
		claims, err := parseAndVerifyHS256(tokenStr, jwtSecret)
		if err != nil {
			c.AbortWithStatusJSON(http.StatusUnauthorized, gin.H{
				"error":   err.Error(),
				"details": "Недействительный или просроченный JWT-токен",
			})
			return
		}

		role := strings.ToUpper(strings.TrimSpace(claims.Role))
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

func parseAndVerifyHS256(tokenStr, secret string) (*jwtClaims, error) {
	parts := strings.Split(tokenStr, ".")
	if len(parts) != 3 {
		return nil, errors.New("malformed jwt token")
	}

	signingInput := parts[0] + "." + parts[1]
	mac := hmac.New(sha256.New, []byte(secret))
	mac.Write([]byte(signingInput))
	expectedSig := mac.Sum(nil)

	actualSig, err := base64.RawURLEncoding.DecodeString(parts[2])
	if err != nil {
		return nil, errors.New("invalid jwt signature encoding")
	}
	if !hmac.Equal(expectedSig, actualSig) {
		return nil, errors.New("invalid jwt signature")
	}

	headerBytes, err := base64.RawURLEncoding.DecodeString(parts[0])
	if err != nil {
		return nil, errors.New("invalid jwt header encoding")
	}
	var hdr jwtHeader
	if err := json.Unmarshal(headerBytes, &hdr); err != nil {
		return nil, errors.New("invalid jwt header json")
	}
	if hdr.Alg != "HS256" {
		return nil, errors.New("unsupported jwt signing algorithm")
	}

	payloadBytes, err := base64.RawURLEncoding.DecodeString(parts[1])
	if err != nil {
		return nil, errors.New("invalid jwt payload encoding")
	}
	var claims jwtClaims
	if err := json.Unmarshal(payloadBytes, &claims); err != nil {
		return nil, errors.New("invalid jwt payload json")
	}

	if claims.Exp > 0 && time.Now().Unix() > claims.Exp {
		return nil, errors.New("jwt token has expired")
	}

	return &claims, nil
}
