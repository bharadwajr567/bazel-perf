package handler

import (
	"net/http"

	"github.com/gin-gonic/gin"
	"github.com/perf/monorepo/inventory/internal/service"
	"go.uber.org/zap"
)

type InventoryHandler struct {
	svc    service.InventoryService
	logger *zap.Logger
}

func NewInventoryHandler(svc service.InventoryService, logger *zap.Logger) *InventoryHandler {
	return &InventoryHandler{svc: svc, logger: logger}
}

type CheckStockRequest struct {
	ProductIDs []string `json:"productIds" binding:"required,min=1"`
}

type CheckStockResponse struct {
	Items        []StockItemDTO `json:"items"`
	AllAvailable bool           `json:"allAvailable"`
}

type StockItemDTO struct {
	ProductID         string `json:"productId"`
	AvailableQuantity int    `json:"availableQuantity"`
	Sufficient        bool   `json:"sufficient"`
}

type ReserveStockRequest struct {
	OrderID string          `json:"orderId" binding:"required"`
	Items   []ReserveItemDTO `json:"items" binding:"required,min=1"`
}

type ReserveItemDTO struct {
	ProductID string `json:"productId" binding:"required"`
	Quantity  int    `json:"quantity" binding:"required,min=1"`
}

func (h *InventoryHandler) Health(c *gin.Context) {
	c.JSON(http.StatusOK, gin.H{"status": "UP"})
}

func (h *InventoryHandler) CheckStock(c *gin.Context) {
	var req CheckStockRequest
	if err := c.ShouldBindJSON(&req); err != nil {
		c.JSON(http.StatusBadRequest, gin.H{"error": err.Error()})
		return
	}

	items, err := h.svc.CheckStock(c.Request.Context(), req.ProductIDs)
	if err != nil {
		h.logger.Error("CheckStock failed", zap.Error(err))
		c.JSON(http.StatusInternalServerError, gin.H{"error": "stock check failed"})
		return
	}

	dtos := make([]StockItemDTO, len(items))
	allAvail := true
	for i, item := range items {
		dtos[i] = StockItemDTO{
			ProductID:         item.ProductID,
			AvailableQuantity: item.AvailableQuantity,
			Sufficient:        item.AvailableQuantity > 0,
		}
		if !dtos[i].Sufficient {
			allAvail = false
		}
	}

	c.JSON(http.StatusOK, CheckStockResponse{Items: dtos, AllAvailable: allAvail})
}

func (h *InventoryHandler) ReserveStock(c *gin.Context) {
	var req ReserveStockRequest
	if err := c.ShouldBindJSON(&req); err != nil {
		c.JSON(http.StatusBadRequest, gin.H{"error": err.Error()})
		return
	}

	items := make([]service.ReserveItem, len(req.Items))
	for i, item := range req.Items {
		items[i] = service.ReserveItem{ProductID: item.ProductID, Quantity: item.Quantity}
	}

	if err := h.svc.ReserveStock(c.Request.Context(), req.OrderID, items); err != nil {
		h.logger.Error("ReserveStock failed", zap.Error(err), zap.String("orderId", req.OrderID))
		c.JSON(http.StatusConflict, gin.H{"error": err.Error()})
		return
	}

	c.JSON(http.StatusOK, gin.H{"success": true})
}

func (h *InventoryHandler) ReleaseStock(c *gin.Context) {
	var req struct {
		OrderID string `json:"orderId" binding:"required"`
	}
	if err := c.ShouldBindJSON(&req); err != nil {
		c.JSON(http.StatusBadRequest, gin.H{"error": err.Error()})
		return
	}
	if err := h.svc.ReleaseStock(c.Request.Context(), req.OrderID); err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": err.Error()})
		return
	}
	c.JSON(http.StatusOK, gin.H{"success": true})
}

func (h *InventoryHandler) GetStockItem(c *gin.Context) {
	productID := c.Param("productId")
	item, err := h.svc.GetStockItem(c.Request.Context(), productID)
	if err != nil {
		c.JSON(http.StatusNotFound, gin.H{"error": err.Error()})
		return
	}
	c.JSON(http.StatusOK, item)
}

func (h *InventoryHandler) ListStockItems(c *gin.Context) {
	c.JSON(http.StatusOK, gin.H{"message": "paginated listing - implement with cursor"})
}
