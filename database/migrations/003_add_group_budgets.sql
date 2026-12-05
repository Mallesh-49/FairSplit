USE fairsplit;

CREATE TABLE group_budgets (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    group_id BIGINT UNSIGNED NOT NULL,
    currency VARCHAR(3) NOT NULL,
    monthly_limit DECIMAL(19, 4) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_group_budgets_group_currency (group_id, currency),
    CONSTRAINT ck_group_budgets_limit_positive CHECK (monthly_limit > 0),
    CONSTRAINT fk_group_budgets_group
        FOREIGN KEY (group_id) REFERENCES expense_groups (id)
        ON DELETE RESTRICT
) ENGINE = InnoDB;


SELECT user, host FROM mysql.user WHERE user = 'fairsplit_app';
SHOW GRANTS FOR 'fairsplit_app'@'localhost';
GRANT ALL PRIVILEGES ON fairsplit.*
TO 'fairsplit_app'@'localhost';