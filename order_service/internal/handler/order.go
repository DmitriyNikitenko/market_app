package handler

import (
	"errors"
	"net/http"
	"order_service/internal/service"
	"strconv"

	"github.com/gin-gonic/gin"
)

type OrderHandler struct {
	service *service.OrderService
}

func NewOrderHandler(service *service.OrderService) *OrderHandler {
	return &OrderHandler{service: service}
}

func (h *OrderHandler) Checkout(c *gin.Context) {
	value, exists := c.Get("userID")
	if !exists {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "userID not found in context"})
		return
	}
	userID := uint64(value.(int64))

	orderID, err := h.service.Checkout(c.Request.Context(), userID)
	if err != nil {
		if errors.Is(err, service.ErrCartEmpty) ||
			errors.Is(err, service.ErrProductsDeleted) ||
			errors.Is(err, service.ErrProductsUnavailable) {
			c.JSON(http.StatusBadRequest, gin.H{
				"error":   err.Error(),
				"details": err.Error(),
			})
			return
		}
		c.JSON(http.StatusInternalServerError, gin.H{
			"error":   err.Error(),
			"details": err.Error(),
		})
		return
	}

	c.JSON(http.StatusCreated, gin.H{"message": "order created", "order_id": orderID})
}

func (h *OrderHandler) DeleteUserData(c *gin.Context) {
	userID, err := strconv.ParseInt(c.Param("user_id"), 10, 64)
	if err != nil || userID <= 0 {
		c.JSON(http.StatusBadRequest, gin.H{"error": "invalid user_id parameter"})
		return
	}

	if err := h.service.DeleteUserData(c.Request.Context(), userID); err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": err.Error()})
		return
	}

	c.JSON(http.StatusOK, gin.H{"message": "user data deleted"})
}
