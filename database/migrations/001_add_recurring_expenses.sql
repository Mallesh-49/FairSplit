USE fairsplit;

CREATE TABLE recurring_expenses (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    group_id BIGINT UNSIGNED NOT NULL,
    created_by_user_id BIGINT UNSIGNED NOT NULL,
    paid_by_user_id BIGINT UNSIGNED NOT NULL,
    description VARCHAR(255) NOT NULL,
    category VARCHAR(60) NOT NULL,
    amount DECIMAL(19, 4) NOT NULL,
    currency CHAR(3) NOT NULL DEFAULT 'USD',
    split_type ENUM('EQUAL', 'CUSTOM', 'PERCENTAGE') NOT NULL,
    frequency ENUM('WEEKLY', 'MONTHLY') NOT NULL,
    start_date DATE NOT NULL,
    next_due_date DATE NOT NULL,
    end_date DATE NULL,
    status ENUM('ACTIVE', 'CANCELLED', 'COMPLETED') NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
        ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_recurring_expenses_id_group (id, group_id),
    KEY ix_recurring_expenses_group_status_due (group_id, status, next_due_date),
    CONSTRAINT ck_recurring_expenses_amount_positive CHECK (amount > 0),
    CONSTRAINT ck_recurring_expenses_dates CHECK (end_date IS NULL OR end_date >= start_date),
    CONSTRAINT fk_recurring_expenses_group
        FOREIGN KEY (group_id) REFERENCES expense_groups (id)
        ON DELETE RESTRICT,
    CONSTRAINT fk_recurring_expenses_creator_member
        FOREIGN KEY (group_id, created_by_user_id)
        REFERENCES group_members (group_id, user_id)
        ON DELETE RESTRICT,
    CONSTRAINT fk_recurring_expenses_payer_member
        FOREIGN KEY (group_id, paid_by_user_id)
        REFERENCES group_members (group_id, user_id)
        ON DELETE RESTRICT
) ENGINE = InnoDB;

CREATE TABLE recurring_expense_splits (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    recurring_expense_id BIGINT UNSIGNED NOT NULL,
    group_id BIGINT UNSIGNED NOT NULL,
    user_id BIGINT UNSIGNED NOT NULL,
    share_amount DECIMAL(19, 4) NOT NULL,
    share_percentage DECIMAL(9, 6) NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_recurring_expense_splits_schedule_user (recurring_expense_id, user_id),
    KEY ix_recurring_expense_splits_group_user (group_id, user_id),
    CONSTRAINT ck_recurring_expense_splits_amount_nonnegative CHECK (share_amount >= 0),
    CONSTRAINT ck_recurring_expense_splits_percentage_range
        CHECK (share_percentage IS NULL OR (share_percentage >= 0 AND share_percentage <= 100)),
    CONSTRAINT fk_recurring_expense_splits_schedule
        FOREIGN KEY (recurring_expense_id, group_id)
        REFERENCES recurring_expenses (id, group_id)
        ON DELETE RESTRICT,
    CONSTRAINT fk_recurring_expense_splits_member
        FOREIGN KEY (group_id, user_id)
        REFERENCES group_members (group_id, user_id)
        ON DELETE RESTRICT
) ENGINE = InnoDB;
