ALTER TABLE customers ADD COLUMN owner_username VARCHAR(40);
UPDATE customers SET owner_username = 'admin';
ALTER TABLE customers
    ALTER COLUMN owner_username SET NOT NULL,
    ADD CONSTRAINT fk_customer_owner FOREIGN KEY (owner_username) REFERENCES accounts (username);
CREATE INDEX idx_customers_owner ON customers (owner_username);
