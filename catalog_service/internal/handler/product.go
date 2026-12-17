package handler

import (
	"catalog_service/internal/model"
	"context"
	"errors"
	"fmt"
	"net/http"
	"path/filepath"
	"strconv"
	"time"

	"github.com/gin-gonic/gin"
	"github.com/jackc/pgx/v5"
)

type ProductService interface {
	GetAll(ctx context.Context) ([]model.Product, error)
	GetByID(ctx context.Context, id int) (model.Product, error)
	Create(ctx context.Context, product model.Product) (model.Product, error)
	Update(ctx context.Context, id int, product model.Product) error
	Delete(ctx context.Context, id int) error
}

type ProductHandler struct {
	service ProductService
}

func NewProductHandler(service ProductService) *ProductHandler {
	return &ProductHandler{service: service}
}

func (h *ProductHandler) GetAll(ctx *gin.Context) {
	products, err := h.service.GetAll(ctx.Request.Context())
	if err != nil {
		ctx.JSON(http.StatusInternalServerError, gin.H{
			"error":   "Error to get menu",
			"details": "Не удалось получить список товаров из базы данных",
		})
		return
	}

	ctx.JSON(http.StatusOK, products)
}

func (h *ProductHandler) GetByID(ctx *gin.Context) {
	id, err := strconv.Atoi(ctx.Param("id"))
	if err != nil || id <= 0 {
		ctx.JSON(http.StatusBadRequest, gin.H{
			"error":   "item id to GET is incorrect",
			"details": "Некорректный ID товара",
		})
		return
	}

	product, err := h.service.GetByID(ctx.Request.Context(), id)
	if err != nil {
		if errors.Is(err, pgx.ErrNoRows) {
			ctx.JSON(http.StatusNotFound, gin.H{
				"error":   "item not found",
				"details": "Товар с указанным ID не найден",
			})
			return
		}
		ctx.JSON(http.StatusInternalServerError, gin.H{
			"error":   "failed to get item",
			"details": err.Error(),
		})
		return
	}

	ctx.JSON(http.StatusOK, product)
}

func (h *ProductHandler) Create(ctx *gin.Context) {
	var input model.Product
	if err := ctx.ShouldBindJSON(&input); err != nil {
		ctx.JSON(http.StatusBadRequest, gin.H{
			"error":   "incorrect JSON format",
			"details": "Некорректный формат данных товара",
		})
		return
	}

	createdProduct, err := h.service.Create(ctx.Request.Context(), input)
	if err != nil {
		ctx.JSON(http.StatusBadRequest, gin.H{
			"error":   err.Error(),
			"details": err.Error(),
		})
		return
	}

	ctx.JSON(http.StatusCreated, createdProduct)
}

func (h *ProductHandler) Update(ctx *gin.Context) {
	id, err := strconv.Atoi(ctx.Param("id"))
	if err != nil || id <= 0 {
		ctx.JSON(http.StatusBadRequest, gin.H{
			"error":   "item id to PUT is incorrect",
			"details": "Некорректный ID товара",
		})
		return
	}

	var input model.Product
	if err := ctx.ShouldBindJSON(&input); err != nil {
		ctx.JSON(http.StatusBadRequest, gin.H{
			"error":   "incorrect JSON format",
			"details": "Некорректный формат данных товара",
		})
		return
	}

	err = h.service.Update(ctx.Request.Context(), id, input)
	if err != nil {
		if errors.Is(err, pgx.ErrNoRows) {
			ctx.JSON(http.StatusNotFound, gin.H{
				"error":   "could not find product",
				"details": "Товар с указанным ID не найден",
			})
			return
		}
		ctx.JSON(http.StatusInternalServerError, gin.H{
			"error":   "could not UPDATE product",
			"details": err.Error(),
		})
		return
	}

	ctx.JSON(http.StatusOK, gin.H{"message": "Product was successfully updated!"})
}

func (h *ProductHandler) Delete(ctx *gin.Context) {
	id, err := strconv.Atoi(ctx.Param("id"))
	if err != nil || id <= 0 {
		ctx.JSON(http.StatusBadRequest, gin.H{
			"error":   "item id to DELETE is incorrect",
			"details": "Некорректный ID товара",
		})
		return
	}

	err = h.service.Delete(ctx.Request.Context(), id)
	if err != nil {
		if errors.Is(err, pgx.ErrNoRows) {
			ctx.JSON(http.StatusNotFound, gin.H{
				"error":   "could not find product",
				"details": "Товар с указанным ID не найден или уже удалён",
			})
			return
		}
		ctx.JSON(http.StatusInternalServerError, gin.H{
			"error":   "could not DELETE product",
			"details": err.Error(),
		})
		return
	}

	ctx.JSON(http.StatusOK, gin.H{"message": "Product was successfully deleted"})
}

func (h *ProductHandler) UploadImage(ctx *gin.Context) {
	file, err := ctx.FormFile("image")
	if err != nil {
		ctx.JSON(http.StatusBadRequest, gin.H{
			"error":   "failed to get image",
			"details": "Файл изображения не найден в поле image",
		})
		return
	}

	extension := filepath.Ext(file.Filename)
	newFileName := fmt.Sprintf("%d%s", time.Now().UnixNano(), extension)
	savePath := "./public/images/" + newFileName

	if err := ctx.SaveUploadedFile(file, savePath); err != nil {
		ctx.JSON(http.StatusInternalServerError, gin.H{
			"error":   "internal server error",
			"details": "Не удалось сохранить файл изображения на сервере",
		})
		return
	}

	imageURL := "/static/images/" + newFileName
	ctx.JSON(http.StatusOK, gin.H{"url": imageURL})
}
