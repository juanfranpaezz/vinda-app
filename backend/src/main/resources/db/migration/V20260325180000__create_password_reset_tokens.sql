CREATE TABLE IF NOT EXISTS password_reset_tokens (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    token      VARCHAR(128) NOT NULL,
    user_account_id BIGINT  NOT NULL,
    expires_at DATETIME(6)  NOT NULL,
    used_at    DATETIME(6)  NULL,
    created_at DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_prt_token (token),
    INDEX idx_prt_user (user_account_id),
    INDEX idx_prt_expires (expires_at),
    CONSTRAINT fk_prt_user FOREIGN KEY (user_account_id) REFERENCES user_accounts(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
