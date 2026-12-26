
CREATE TABLE customers (
                           id INTEGER PRIMARY KEY,
                           name VARCHAR(255) NOT NULL,
                           age INTEGER NOT NULL CHECK (age >= 0)
);

CREATE TABLE vehicles (
                          id INTEGER PRIMARY KEY,
                          vehicle_type VARCHAR(20) NOT NULL,
                          model VARCHAR(255) NOT NULL,
                          price_per_hour DOUBLE PRECISION NOT NULL
                              CHECK (price_per_hour >= 0),
                          current_renter_id INTEGER,

                          CONSTRAINT fk_vehicles_current_renter
                              FOREIGN KEY (current_renter_id)
                                  REFERENCES customers (id)
                                  ON DELETE RESTRICT,

                          CONSTRAINT chk_vehicles_type
                              CHECK (vehicle_type IN ('car', 'scooter'))
);
