ALTER TABLE product ADD COLUMN stock INTEGER NOT NULL DEFAULT 0;
ALTER TABLE product ADD CONSTRAINT chk_product_stock_not_negative CHECK (stock >= 0);
