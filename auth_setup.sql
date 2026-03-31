USE crime_db;

CREATE TABLE IF NOT EXISTS USERS (
    user_id       INT          PRIMARY KEY AUTO_INCREMENT,
    username      VARCHAR(50)  NOT NULL UNIQUE,
    password_hash VARCHAR(64)  NOT NULL,         -- SHA-256 hex
    role          ENUM('admin','viewer')          NOT NULL DEFAULT 'viewer',
    created_at    TIMESTAMP                       DEFAULT CURRENT_TIMESTAMP
);

INSERT IGNORE INTO USERS (username, password_hash, role)
VALUES (
    'admin',
    SHA2('admin123', 256),   -- SHA-256 of 'admin123'
    'admin'
);
SELECT user_id, username, role, created_at FROM USERS;
