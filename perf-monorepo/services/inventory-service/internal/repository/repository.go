package repository

import (
	"context"

	"github.com/perf/monorepo/inventory/internal/model"
)

type ReserveItem struct {
	ProductID string
	Quantity  int
}

type InventoryRepository interface {
	GetStockItems(ctx context.Context, productIDs []string) ([]model.StockItem, error)
	ReserveStock(ctx context.Context, orderID string, items []ReserveItem) error
	ReleaseReservation(ctx context.Context, orderID string) error
	Close()
}
