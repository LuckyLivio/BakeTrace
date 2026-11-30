CREATE TABLE production (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    document_no VARCHAR(64) NOT NULL UNIQUE,
    request_id VARCHAR(64) NOT NULL UNIQUE,
    output_lot_id BIGINT NOT NULL UNIQUE,
    output_quantity DECIMAL(18,3) NOT NULL CHECK (output_quantity > 0),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (output_lot_id) REFERENCES lot(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

CREATE TABLE prod_input (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    production_id BIGINT NOT NULL,
    line_no INT NOT NULL CHECK (line_no > 0),
    input_lot_id BIGINT NOT NULL,
    quantity DECIMAL(18,3) NOT NULL CHECK (quantity > 0),
    UNIQUE (production_id, line_no),
    FOREIGN KEY (production_id) REFERENCES production(id),
    FOREIGN KEY (input_lot_id) REFERENCES lot(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

CREATE INDEX ix_prod_input_lot_production ON prod_input(input_lot_id, production_id);

CREATE TABLE store (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    name VARCHAR(100) NOT NULL UNIQUE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

CREATE TABLE shipment (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    document_no VARCHAR(64) NOT NULL UNIQUE,
    request_id VARCHAR(64) NOT NULL UNIQUE,
    store_id BIGINT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (store_id) REFERENCES store(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

CREATE TABLE ship_line (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    shipment_id BIGINT NOT NULL,
    line_no INT NOT NULL CHECK (line_no > 0),
    lot_id BIGINT NOT NULL,
    quantity DECIMAL(18,3) NOT NULL CHECK (quantity > 0 AND quantity = FLOOR(quantity)),
    UNIQUE (shipment_id, line_no),
    FOREIGN KEY (shipment_id) REFERENCES shipment(id),
    FOREIGN KEY (lot_id) REFERENCES lot(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

CREATE INDEX ix_ship_line_lot_shipment ON ship_line(lot_id, shipment_id);

INSERT INTO item (name, category, unit)
SELECT '奶油馅', 'SEMI', 'g'
WHERE NOT EXISTS (SELECT 1 FROM item WHERE name = '奶油馅' AND category = 'SEMI');

INSERT INTO item (name, category, unit)
SELECT '奶油蛋糕', 'FINISHED', '件'
WHERE NOT EXISTS (SELECT 1 FROM item WHERE name = '奶油蛋糕' AND category = 'FINISHED');

INSERT INTO item (name, category, unit)
SELECT '淡奶油', 'RAW', 'g'
WHERE NOT EXISTS (SELECT 1 FROM item WHERE name = '淡奶油' AND category = 'RAW');

INSERT INTO item (name, category, unit)
SELECT '蛋糕预拌粉', 'RAW', 'g'
WHERE NOT EXISTS (SELECT 1 FROM item WHERE name = '蛋糕预拌粉' AND category = 'RAW');

INSERT INTO store (id, name) VALUES (1, '东店'), (2, '西店');
