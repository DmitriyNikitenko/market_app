package handler

import (
	"bytes"
	"catalog_service/internal/model"
	"catalog_service/internal/pkg"
	"context"
	"encoding/json"
	"errors"
	"net/http"
	"net/http/httptest"
	"testing"

	"github.com/gin-gonic/gin"
	"github.com/jackc/pgx/v5"
)

type mockProductService struct {
	products []model.Product
	product  model.Product
	err      error
}

func (m *mockProductService) GetAll(ctx context.Context) ([]model.Product, error) {
	return m.products, m.err
}

func (m *mockProductService) GetByID(ctx context.Context, id int) (model.Product, error) {
	return m.product, m.err
}

func (m *mockProductService) Create(ctx context.Context, p model.Product) (model.Product, error) {
	if m.err != nil {
		return model.Product{}, m.err
	}
	p.ID = 1
	return p, nil
}

func (m *mockProductService) Update(ctx context.Context, id int, p model.Product) error {
	return m.err
}

func (m *mockProductService) Delete(ctx context.Context, id int) error {
	return m.err
}

func setupProductRouter(svc ProductService) *gin.Engine {
	gin.SetMode(gin.TestMode)
	r := gin.New()
	h := NewProductHandler(svc)
	r.GET("/api/menu", h.GetAll)
	r.GET("/api/menu/:id", h.GetByID)
	r.POST("/api/menu", h.Create)
	r.PUT("/api/menu/:id", h.Update)
	r.DELETE("/api/menu/:id", h.Delete)
	r.POST("/api/menu/image", h.UploadImage)
	return r
}

func TestProductHandler_GetAll(t *testing.T) {
	r := setupProductRouter(&mockProductService{
		products: []model.Product{{ID: 1, Name: "Latte", Price: 290}},
	})
	w := httptest.NewRecorder()
	r.ServeHTTP(w, httptest.NewRequest(http.MethodGet, "/api/menu", nil))
	if w.Code != http.StatusOK {
		t.Fatalf("expected status 200, got %d", w.Code)
	}

	rErr := setupProductRouter(&mockProductService{err: errors.New("db failure")})
	wErr := httptest.NewRecorder()
	rErr.ServeHTTP(wErr, httptest.NewRequest(http.MethodGet, "/api/menu", nil))
	if wErr.Code != http.StatusInternalServerError {
		t.Fatalf("expected status 500, got %d", wErr.Code)
	}
}

func TestProductHandler_GetByID(t *testing.T) {
	r := setupProductRouter(&mockProductService{
		product: model.Product{ID: 1, Name: "Espresso", Price: 200},
	})

	wBad := httptest.NewRecorder()
	r.ServeHTTP(wBad, httptest.NewRequest(http.MethodGet, "/api/menu/abc", nil))
	if wBad.Code != http.StatusBadRequest {
		t.Errorf("expected status 400, got %d", wBad.Code)
	}

	wOK := httptest.NewRecorder()
	r.ServeHTTP(wOK, httptest.NewRequest(http.MethodGet, "/api/menu/1", nil))
	if wOK.Code != http.StatusOK {
		t.Errorf("expected status 200, got %d", wOK.Code)
	}

	rNotFound := setupProductRouter(&mockProductService{err: pgx.ErrNoRows})
	wNF := httptest.NewRecorder()
	rNotFound.ServeHTTP(wNF, httptest.NewRequest(http.MethodGet, "/api/menu/99", nil))
	if wNF.Code != http.StatusNotFound {
		t.Errorf("expected status 404, got %d", wNF.Code)
	}
}

func TestProductHandler_Create(t *testing.T) {
	r := setupProductRouter(&mockProductService{})

	wBadJSON := httptest.NewRecorder()
	r.ServeHTTP(wBadJSON, httptest.NewRequest(http.MethodPost, "/api/menu", bytes.NewBufferString("{bad")))
	if wBadJSON.Code != http.StatusBadRequest {
		t.Errorf("expected status 400, got %d", wBadJSON.Code)
	}

	body, _ := json.Marshal(model.Product{Name: "Cappuccino", Price: 260, Category: "Coffee"})
	wOK := httptest.NewRecorder()
	r.ServeHTTP(wOK, httptest.NewRequest(http.MethodPost, "/api/menu", bytes.NewBuffer(body)))
	if wOK.Code != http.StatusCreated {
		t.Errorf("expected status 201, got %d", wOK.Code)
	}

	rErr := setupProductRouter(&mockProductService{err: errors.New("validation failed")})
	wErr := httptest.NewRecorder()
	rErr.ServeHTTP(wErr, httptest.NewRequest(http.MethodPost, "/api/menu", bytes.NewBuffer(body)))
	if wErr.Code != http.StatusBadRequest {
		t.Errorf("expected status 400 on service error, got %d", wErr.Code)
	}
}

func TestProductHandler_UpdateAndDelete(t *testing.T) {
	body, _ := json.Marshal(model.Product{Name: "Mocha", Price: 310})

	rOK := setupProductRouter(&mockProductService{})
	wBadID := httptest.NewRecorder()
	rOK.ServeHTTP(wBadID, httptest.NewRequest(http.MethodPut, "/api/menu/abc", bytes.NewBuffer(body)))
	if wBadID.Code != http.StatusBadRequest {
		t.Errorf("expected 400 on invalid Update id, got %d", wBadID.Code)
	}

	wBadJSON := httptest.NewRecorder()
	rOK.ServeHTTP(wBadJSON, httptest.NewRequest(http.MethodPut, "/api/menu/1", bytes.NewBufferString("{bad")))
	if wBadJSON.Code != http.StatusBadRequest {
		t.Errorf("expected 400 on invalid Update JSON, got %d", wBadJSON.Code)
	}

	wUpdOK := httptest.NewRecorder()
	rOK.ServeHTTP(wUpdOK, httptest.NewRequest(http.MethodPut, "/api/menu/1", bytes.NewBuffer(body)))
	if wUpdOK.Code != http.StatusOK {
		t.Errorf("expected 200 on Update, got %d", wUpdOK.Code)
	}

	rNotFound := setupProductRouter(&mockProductService{err: pgx.ErrNoRows})
	wUpdNF := httptest.NewRecorder()
	rNotFound.ServeHTTP(wUpdNF, httptest.NewRequest(http.MethodPut, "/api/menu/99", bytes.NewBuffer(body)))
	if wUpdNF.Code != http.StatusNotFound {
		t.Errorf("expected 404 on Update, got %d", wUpdNF.Code)
	}

	rErr := setupProductRouter(&mockProductService{err: errors.New("db failure")})
	wUpdErr := httptest.NewRecorder()
	rErr.ServeHTTP(wUpdErr, httptest.NewRequest(http.MethodPut, "/api/menu/1", bytes.NewBuffer(body)))
	if wUpdErr.Code != http.StatusInternalServerError {
		t.Errorf("expected 500 on Update error, got %d", wUpdErr.Code)
	}

	wDelBadID := httptest.NewRecorder()
	rOK.ServeHTTP(wDelBadID, httptest.NewRequest(http.MethodDelete, "/api/menu/abc", nil))
	if wDelBadID.Code != http.StatusBadRequest {
		t.Errorf("expected 400 on invalid Delete id, got %d", wDelBadID.Code)
	}

	wDelNF := httptest.NewRecorder()
	rNotFound.ServeHTTP(wDelNF, httptest.NewRequest(http.MethodDelete, "/api/menu/99", nil))
	if wDelNF.Code != http.StatusNotFound {
		t.Errorf("expected 404 on Delete, got %d", wDelNF.Code)
	}

	wDelErr := httptest.NewRecorder()
	rErr.ServeHTTP(wDelErr, httptest.NewRequest(http.MethodDelete, "/api/menu/1", nil))
	if wDelErr.Code != http.StatusInternalServerError {
		t.Errorf("expected 500 on Delete error, got %d", wDelErr.Code)
	}

	wDelOK := httptest.NewRecorder()
	rOK.ServeHTTP(wDelOK, httptest.NewRequest(http.MethodDelete, "/api/menu/1", nil))
	if wDelOK.Code != http.StatusOK {
		t.Errorf("expected 200 on Delete, got %d", wDelOK.Code)
	}
}

func TestProductHandler_UploadImageAndLoggerMiddleware(t *testing.T) {
	t.Setenv("LOGGER_FOLDER", t.TempDir())
	logger, err := pkg.NewLogger(pkg.NewConfigMust())
	if err != nil {
		t.Fatalf("failed to init logger: %v", err)
	}
	defer logger.Close()

	gin.SetMode(gin.TestMode)
	r := gin.New()
	r.Use(LoggerMiddleware(logger))
	h := NewProductHandler(&mockProductService{})
	r.POST("/api/menu/image", h.UploadImage)

	w := httptest.NewRecorder()
	r.ServeHTTP(w, httptest.NewRequest(http.MethodPost, "/api/menu/image", nil))
	if w.Code != http.StatusBadRequest {
		t.Errorf("expected 400 when image file is missing, got %d", w.Code)
	}
}
