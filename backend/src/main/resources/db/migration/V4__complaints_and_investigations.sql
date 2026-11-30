CREATE TABLE complaint (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    store_id BIGINT NOT NULL,
    lot_id BIGINT NOT NULL,
    ship_line_id BIGINT,
    description VARCHAR(500) NOT NULL,
    created_by VARCHAR(64) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (store_id) REFERENCES store(id),
    FOREIGN KEY (lot_id) REFERENCES lot(id),
    FOREIGN KEY (ship_line_id) REFERENCES ship_line(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

CREATE TABLE complaint_match (
    complaint_id BIGINT NOT NULL,
    ship_line_id BIGINT NOT NULL,
    PRIMARY KEY (complaint_id, ship_line_id),
    FOREIGN KEY (complaint_id) REFERENCES complaint(id),
    FOREIGN KEY (ship_line_id) REFERENCES ship_line(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

CREATE TABLE investigation (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    complaint_a_id BIGINT NOT NULL,
    complaint_b_id BIGINT NOT NULL,
    created_by VARCHAR(64) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CHECK (complaint_a_id < complaint_b_id),
    UNIQUE (complaint_a_id,complaint_b_id),
    FOREIGN KEY (complaint_a_id) REFERENCES complaint(id),
    FOREIGN KEY (complaint_b_id) REFERENCES complaint(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;
