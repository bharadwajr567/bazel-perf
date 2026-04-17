package model

import "time"

type StockItem struct {
	ProductID           string    `db:"product_id" json:"productId"`
	AvailableQuantity   int       `db:"available_quantity" json:"availableQuantity"`
	ReservedQuantity    int       `db:"reserved_quantity" json:"reservedQuantity"`
	WarehouseLocation   string    `db:"warehouse_location" json:"warehouseLocation"`
	LastRestockedAt     time.Time `db:"last_restocked_at" json:"lastRestockedAt"`
	UpdatedAt           time.Time `db:"updated_at" json:"updatedAt"`
}

func (s *StockItem) TotalQuantity() int {
	return s.AvailableQuantity + s.ReservedQuantity
}

func (s *StockItem) CanFulfill(qty int) bool {
	return s.AvailableQuantity >= qty
}

type Reservation struct {
	OrderID   string    `db:"order_id" json:"orderId"`
	ProductID string    `db:"product_id" json:"productId"`
	Quantity  int       `db:"quantity" json:"quantity"`
	CreatedAt time.Time `db:"created_at" json:"createdAt"`
	ExpiresAt time.Time `db:"expires_at" json:"expiresAt"`
}
