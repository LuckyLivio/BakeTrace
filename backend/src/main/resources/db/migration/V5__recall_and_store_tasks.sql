CREATE TABLE recall (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    document_no VARCHAR(64) NOT NULL UNIQUE,
    investigation_id BIGINT NOT NULL UNIQUE,
    reason VARCHAR(512) NOT NULL,
    confirmed_by VARCHAR(64) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (investigation_id) REFERENCES investigation(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

CREATE TABLE recall_root (
    recall_id BIGINT NOT NULL,
    lot_id BIGINT NOT NULL,
    PRIMARY KEY (recall_id, lot_id),
    FOREIGN KEY (recall_id) REFERENCES recall(id),
    FOREIGN KEY (lot_id) REFERENCES lot(id)
) ENGINE=InnoDB;

CREATE TABLE recall_lot (
    recall_id BIGINT NOT NULL,
    lot_id BIGINT NOT NULL,
    frozen_quantity DECIMAL(18,3) NOT NULL CHECK (frozen_quantity >= 0),
    PRIMARY KEY (recall_id, lot_id),
    FOREIGN KEY (recall_id) REFERENCES recall(id),
    FOREIGN KEY (lot_id) REFERENCES lot(id)
) ENGINE=InnoDB;

CREATE TABLE store_task (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    recall_id BIGINT NOT NULL,
    store_id BIGINT NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','COMPLETED')),
    completed_by VARCHAR(64),
    completed_at TIMESTAMP NULL,
    UNIQUE (recall_id, store_id),
    FOREIGN KEY (recall_id) REFERENCES recall(id),
    FOREIGN KEY (store_id) REFERENCES store(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

CREATE TABLE task_line (
    task_id BIGINT NOT NULL,
    lot_id BIGINT NOT NULL,
    expected_quantity DECIMAL(18,0) NOT NULL CHECK (expected_quantity > 0),
    received_quantity DECIMAL(18,0) CHECK (received_quantity >= 0),
    remaining_quantity DECIMAL(18,0) CHECK (remaining_quantity >= 0),
    sold_quantity DECIMAL(18,0) CHECK (sold_quantity >= 0),
    difference_note VARCHAR(512),
    PRIMARY KEY (task_id, lot_id),
    FOREIGN KEY (task_id) REFERENCES store_task(id),
    FOREIGN KEY (lot_id) REFERENCES lot(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;
