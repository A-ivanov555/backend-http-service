ALTER TABLE customers
    ADD COLUMN rental_count INTEGER NOT NULL DEFAULT 0;

ALTER TABLE customers
    ADD CONSTRAINT chk_customers_rental_count
        CHECK (rental_count >= 0);