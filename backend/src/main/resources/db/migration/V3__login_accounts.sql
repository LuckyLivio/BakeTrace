CREATE TABLE app_account (
    username VARCHAR(40) PRIMARY KEY,
    display_name VARCHAR(80) NOT NULL,
    role_name VARCHAR(16) NOT NULL,
    store_id BIGINT,
    salt VARCHAR(64) NOT NULL,
    password_hash VARCHAR(128) NOT NULL,
    CHECK ((role_name IN ('WAREHOUSE','QUALITY') AND store_id IS NULL)
        OR (role_name = 'STORE' AND store_id IS NOT NULL)),
    FOREIGN KEY (store_id) REFERENCES store(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;
