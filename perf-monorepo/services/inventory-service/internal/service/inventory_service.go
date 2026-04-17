package service

import (
	"context"
	"fmt"

	"github.com/perf/monorepo/inventory/internal/model"
	"github.com/perf/monorepo/inventory/internal/repository"
	"go.uber.org/zap"
)

type InventoryService interface {
	CheckStock(ctx context.Context, productIDs []string) ([]model.StockItem, error)
	ReserveStock(ctx context.Context, orderID string, items []ReserveItem) error
	ReleaseStock(ctx context.Context, orderID string) error
	GetStockItem(ctx context.Context, productID string) (*model.StockItem, error)
}

type ReserveItem struct {
	ProductID string
	Quantity  int
}

type inventoryService struct {
	repo   repository.InventoryRepository
	logger *zap.Logger
}

func NewInventoryService(repo repository.InventoryRepository, logger *zap.Logger) InventoryService {
	return &inventoryService{repo: repo, logger: logger}
}

func (s *inventoryService) CheckStock(ctx context.Context, productIDs []string) ([]model.StockItem, error) {
	s.logger.Debug("checking stock", zap.Strings("productIds", productIDs))
	items, err := s.repo.GetStockItems(ctx, productIDs)
	if err != nil {
		return nil, fmt.Errorf("repository.GetStockItems: %w", err)
	}
	return items, nil
}

func (s *inventoryService) ReserveStock(ctx context.Context, orderID string, items []ReserveItem) error {
	s.logger.Info("reserving stock", zap.String("orderId", orderID), zap.Int("items", len(items)))

	// Validate all items can be fulfilled before reserving any (all-or-nothing)
	productIDs := make([]string, len(items))
	for i, item := range items {
		productIDs[i] = item.ProductID
	}

	stockItems, err := s.repo.GetStockItems(ctx, productIDs)
	if err != nil {
		return fmt.Errorf("pre-check failed: %w", err)
	}

	stockMap := make(map[string]*model.StockItem, len(stockItems))
	for i := range stockItems {
		stockMap[stockItems[i].ProductID] = &stockItems[i]
	}

	for _, item := range items {
		stock, ok := stockMap[item.ProductID]
		if !ok {
			return fmt.Errorf("product %s not found in inventory", item.ProductID)
		}
		if !stock.CanFulfill(item.Quantity) {
			return fmt.Errorf("insufficient stock for %s: need %d, have %d",
				item.ProductID, item.Quantity, stock.AvailableQuantity)
		}
	}

	// All checks passed — reserve
	repoItems := make([]repository.ReserveItem, len(items))
	for i, item := range items {
		repoItems[i] = repository.ReserveItem{ProductID: item.ProductID, Quantity: item.Quantity}
	}

	if err := s.repo.ReserveStock(ctx, orderID, repoItems); err != nil {
		return fmt.Errorf("repository.ReserveStock: %w", err)
	}
	return nil
}

func (s *inventoryService) ReleaseStock(ctx context.Context, orderID string) error {
	s.logger.Info("releasing stock", zap.String("orderId", orderID))
	return s.repo.ReleaseReservation(ctx, orderID)
}

func (s *inventoryService) GetStockItem(ctx context.Context, productID string) (*model.StockItem, error) {
	items, err := s.repo.GetStockItems(ctx, []string{productID})
	if err != nil {
		return nil, err
	}
	if len(items) == 0 {
		return nil, fmt.Errorf("product %s not found", productID)
	}
	return &items[0], nil
}
