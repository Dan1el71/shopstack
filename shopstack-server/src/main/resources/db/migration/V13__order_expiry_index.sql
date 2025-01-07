-- The unpaid-order sweep filters by status and creation time. This composite
-- index keeps the query cheap as the orders table grows.
CREATE INDEX idx_orders_status_created ON orders (status, created_at);
