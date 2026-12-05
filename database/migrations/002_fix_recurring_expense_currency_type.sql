USE fairsplit;

ALTER TABLE recurring_expenses
    MODIFY COLUMN currency VARCHAR(3) NOT NULL DEFAULT 'USD';
