CREATE DATABASE IF NOT EXISTS fairsplit
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_0900_ai_ci;

USE fairsplit;

CREATE TABLE users (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    email VARCHAR(254) NOT NULL,
    password_hash VARCHAR(60) NOT NULL,
    display_name VARCHAR(100) NOT NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
        ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_users_email (email)
) ENGINE = InnoDB;

CREATE TABLE expense_groups (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    name VARCHAR(120) NOT NULL,
    description VARCHAR(500) NULL,
    created_by_user_id BIGINT UNSIGNED NOT NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
        ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    KEY ix_expense_groups_created_by (created_by_user_id),
    CONSTRAINT fk_expense_groups_creator
        FOREIGN KEY (created_by_user_id) REFERENCES users (id)
        ON DELETE RESTRICT
) ENGINE = InnoDB;

CREATE TABLE group_members (
    group_id BIGINT UNSIGNED NOT NULL,
    user_id BIGINT UNSIGNED NOT NULL,
    role ENUM('OWNER', 'ADMIN', 'MEMBER') NOT NULL DEFAULT 'MEMBER',
    status ENUM('ACTIVE', 'LEFT') NOT NULL DEFAULT 'ACTIVE',
    joined_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (group_id, user_id),
    KEY ix_group_members_user_status (user_id, status),
    CONSTRAINT fk_group_members_group
        FOREIGN KEY (group_id) REFERENCES expense_groups (id)
        ON DELETE RESTRICT,
    CONSTRAINT fk_group_members_user
        FOREIGN KEY (user_id) REFERENCES users (id)
        ON DELETE RESTRICT
) ENGINE = InnoDB;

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

CREATE TABLE group_activities (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    group_id BIGINT UNSIGNED NOT NULL,
    actor_user_id BIGINT UNSIGNED NOT NULL,
    event_type VARCHAR(40) NOT NULL,
    summary VARCHAR(500) NOT NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    KEY ix_group_activities_group_created (group_id, created_at, id),
    CONSTRAINT fk_group_activities_group
        FOREIGN KEY (group_id) REFERENCES expense_groups (id)
        ON DELETE RESTRICT,
    CONSTRAINT fk_group_activities_actor
        FOREIGN KEY (actor_user_id) REFERENCES users (id)
        ON DELETE RESTRICT
) ENGINE = InnoDB;

CREATE TABLE expenses (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    group_id BIGINT UNSIGNED NOT NULL,
    paid_by_user_id BIGINT UNSIGNED NOT NULL,
    created_by_user_id BIGINT UNSIGNED NOT NULL,
    description VARCHAR(255) NOT NULL,
    category VARCHAR(60) NOT NULL,
    amount DECIMAL(19, 4) NOT NULL,
    currency CHAR(3) NOT NULL DEFAULT 'USD',
    split_type ENUM('EQUAL', 'CUSTOM', 'PERCENTAGE') NOT NULL,
    expense_date DATE NOT NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
        ON UPDATE CURRENT_TIMESTAMP(6),
    deleted_at TIMESTAMP(6) NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_expenses_id_group (id, group_id),
    KEY ix_expenses_group_date (group_id, expense_date, id),
    KEY ix_expenses_payer (group_id, paid_by_user_id),
    CONSTRAINT ck_expenses_amount_positive CHECK (amount > 0),
    CONSTRAINT fk_expenses_group
        FOREIGN KEY (group_id) REFERENCES expense_groups (id)
        ON DELETE RESTRICT,
    CONSTRAINT fk_expenses_payer_member
        FOREIGN KEY (group_id, paid_by_user_id)
        REFERENCES group_members (group_id, user_id)
        ON DELETE RESTRICT,
    CONSTRAINT fk_expenses_creator_member
        FOREIGN KEY (group_id, created_by_user_id)
        REFERENCES group_members (group_id, user_id)
        ON DELETE RESTRICT
) ENGINE = InnoDB;

CREATE TABLE expense_splits (
    expense_id BIGINT UNSIGNED NOT NULL,
    group_id BIGINT UNSIGNED NOT NULL,
    user_id BIGINT UNSIGNED NOT NULL,
    share_amount DECIMAL(19, 4) NOT NULL,
    share_percentage DECIMAL(9, 6) NULL,
    PRIMARY KEY (expense_id, user_id),
    KEY ix_expense_splits_group_user (group_id, user_id),
    CONSTRAINT ck_expense_splits_amount_nonnegative CHECK (share_amount >= 0),
    CONSTRAINT ck_expense_splits_percentage_range
        CHECK (share_percentage IS NULL OR (share_percentage >= 0 AND share_percentage <= 100)),
    CONSTRAINT fk_expense_splits_expense
        FOREIGN KEY (expense_id, group_id)
        REFERENCES expenses (id, group_id)
        ON DELETE RESTRICT,
    CONSTRAINT fk_expense_splits_member
        FOREIGN KEY (group_id, user_id)
        REFERENCES group_members (group_id, user_id)
        ON DELETE RESTRICT
) ENGINE = InnoDB;

CREATE TABLE recurring_expenses (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    group_id BIGINT UNSIGNED NOT NULL,
    created_by_user_id BIGINT UNSIGNED NOT NULL,
    paid_by_user_id BIGINT UNSIGNED NOT NULL,
    description VARCHAR(255) NOT NULL,
    category VARCHAR(60) NOT NULL,
    amount DECIMAL(19, 4) NOT NULL,
    currency VARCHAR(3) NOT NULL DEFAULT 'USD',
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

CREATE TABLE settlements (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    group_id BIGINT UNSIGNED NOT NULL,
    from_user_id BIGINT UNSIGNED NOT NULL,
    to_user_id BIGINT UNSIGNED NOT NULL,
    recorded_by_user_id BIGINT UNSIGNED NOT NULL,
    amount DECIMAL(19, 4) NOT NULL,
    currency CHAR(3) NOT NULL DEFAULT 'USD',
    status ENUM('PENDING', 'COMPLETED', 'CANCELLED') NOT NULL DEFAULT 'PENDING',
    note VARCHAR(255) NULL,
    settled_at TIMESTAMP(6) NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
        ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    KEY ix_settlements_group_status_date (group_id, status, created_at),
    KEY ix_settlements_from_member (group_id, from_user_id),
    KEY ix_settlements_to_member (group_id, to_user_id),
    CONSTRAINT ck_settlements_amount_positive CHECK (amount > 0),
    CONSTRAINT ck_settlements_distinct_members CHECK (from_user_id <> to_user_id),
    CONSTRAINT fk_settlements_group
        FOREIGN KEY (group_id) REFERENCES expense_groups (id)
        ON DELETE RESTRICT,
    CONSTRAINT fk_settlements_from_member
        FOREIGN KEY (group_id, from_user_id)
        REFERENCES group_members (group_id, user_id)
        ON DELETE RESTRICT,
    CONSTRAINT fk_settlements_to_member
        FOREIGN KEY (group_id, to_user_id)
        REFERENCES group_members (group_id, user_id)
        ON DELETE RESTRICT,
    CONSTRAINT fk_settlements_recorder_member
        FOREIGN KEY (group_id, recorded_by_user_id)
        REFERENCES group_members (group_id, user_id)
        ON DELETE RESTRICT
) ENGINE = InnoDB;

CREATE TABLE invitations (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    group_id BIGINT UNSIGNED NOT NULL,
    created_by_user_id BIGINT UNSIGNED NOT NULL,
    invited_email VARCHAR(254) NULL,
    token_hash BINARY(32) NOT NULL,
    status ENUM('PENDING', 'ACCEPTED', 'REVOKED', 'EXPIRED') NOT NULL DEFAULT 'PENDING',
    expires_at TIMESTAMP(6) NOT NULL,
    accepted_by_user_id BIGINT UNSIGNED NULL,
    accepted_at TIMESTAMP(6) NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_invitations_token_hash (token_hash),
    KEY ix_invitations_group_status_expiry (group_id, status, expires_at),
    KEY ix_invitations_email (invited_email),
    CONSTRAINT fk_invitations_group
        FOREIGN KEY (group_id) REFERENCES expense_groups (id)
        ON DELETE RESTRICT,
    CONSTRAINT fk_invitations_creator_member
        FOREIGN KEY (group_id, created_by_user_id)
        REFERENCES group_members (group_id, user_id)
        ON DELETE RESTRICT,
    CONSTRAINT fk_invitations_acceptor
        FOREIGN KEY (accepted_by_user_id) REFERENCES users (id)
        ON DELETE RESTRICT
) ENGINE = InnoDB;




USE fairsplit;

SHOW CREATE TABLE expenses;


SELECT DATABASE();
SHOW FULL COLUMNS FROM expenses LIKE 'currency';

ALTER TABLE expenses
MODIFY COLUMN currency VARCHAR(3);