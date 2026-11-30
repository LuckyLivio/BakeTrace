CREATE TABLE item (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    name VARCHAR(100) NOT NULL,
    category VARCHAR(16) NOT NULL,
    unit VARCHAR(16) NOT NULL,
    UNIQUE (name, category)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

CREATE TABLE lot (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    item_id BIGINT NOT NULL,
    lot_no VARCHAR(64) NOT NULL UNIQUE,
    on_hand DECIMAL(18,3) NOT NULL CHECK (on_hand >= 0),
    status VARCHAR(8) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'HELD')),
    FOREIGN KEY (item_id) REFERENCES item(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

CREATE TABLE receipt (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    lot_id BIGINT NOT NULL UNIQUE,
    receipt_no VARCHAR(64) NOT NULL UNIQUE,
    quantity DECIMAL(18,3) NOT NULL CHECK (quantity > 0),
    source_ref VARCHAR(128) NOT NULL,
    request_id VARCHAR(64) NOT NULL UNIQUE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (lot_id) REFERENCES lot(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

CREATE TABLE inventory_guard (
    id INTEGER PRIMARY KEY CHECK (id = 1)
) ENGINE=InnoDB;

INSERT INTO inventory_guard (id) VALUES (1);
INSERT INTO item (id, name, category, unit) VALUES (1, '黄油', 'RAW', 'g');
