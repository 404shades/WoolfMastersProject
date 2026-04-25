ALTER TABLE product ALTER COLUMN price TYPE NUMERIC(12, 2) USING ROUND(price::NUMERIC, 2);
ALTER TABLE product ADD CONSTRAINT chk_product_price_not_negative CHECK (price IS NULL OR price >= 0);
