# FairSplit database design

The initial schema is in [`schema.sql`](schema.sql). It targets MySQL 8.0 with
InnoDB, `utf8mb4`, and enforced `CHECK` constraints (MySQL 8.0.16 or newer).

## Entity relationships

```mermaid
erDiagram
    USERS ||--o{ EXPENSE_GROUPS : creates
    USERS ||--o{ GROUP_MEMBERS : joins
    EXPENSE_GROUPS ||--o{ GROUP_MEMBERS : contains
    EXPENSE_GROUPS ||--o{ GROUP_BUDGETS : limits
    EXPENSE_GROUPS ||--o{ GROUP_ACTIVITIES : records
    EXPENSE_GROUPS ||--o{ EXPENSES : records
    GROUP_MEMBERS ||--o{ EXPENSES : pays_or_creates
    EXPENSES ||--o{ EXPENSE_SPLITS : allocates
    GROUP_MEMBERS ||--o{ EXPENSE_SPLITS : owes_share
    EXPENSE_GROUPS ||--o{ RECURRING_EXPENSES : schedules
    RECURRING_EXPENSES ||--o{ RECURRING_EXPENSE_SPLITS : allocates
    GROUP_MEMBERS ||--o{ SETTLEMENTS : sends_or_receives
    EXPENSE_GROUPS ||--o{ SETTLEMENTS : tracks
    GROUP_MEMBERS ||--o{ INVITATIONS : creates
    EXPENSE_GROUPS ||--o{ INVITATIONS : invites_to
    USERS ||--o{ INVITATIONS : accepts
```

`GROUP_MEMBERS` is the association between users and groups. Its composite
primary key `(group_id, user_id)` prevents duplicate memberships. Expenses,
splits, settlements, and invitation creators reference this association so
their users must belong to the relevant group. The repeated `group_id` in
`EXPENSE_SPLITS` is intentional: it lets a composite foreign key enforce that
the split participant and the expense belong to the same group.
Recurring schedules use the same group-member relationship for their creator,
payer, and split participants; each confirmed occurrence becomes a normal
expense with its own split rows.

## Tables

| Table | Purpose | Important constraints |
| --- | --- | --- |
| `users` | Account identity and password hash | Unique email; never store a plaintext password |
| `expense_groups` | Shared group metadata and creator | Creator references an existing user |
| `group_members` | User membership, role, and active/left state | `(group_id, user_id)` primary key |
| `group_budgets` | Monthly spending limit per group and currency | Unique group/currency; positive `DECIMAL(19,4)` limit |
| `group_activities` | Recent auditable group actions | Group and actor references; indexed by group and creation time |
| `expenses` | Expense amount, payer, creator, category, and date | Positive `DECIMAL(19,4)` amount; payer and creator are group members |
| `expense_splits` | Per-user share of an expense | Unique participant per expense; nonnegative amount; participant belongs to the expense group |
| `recurring_expenses` | Repeating expense template and next reminder date | Weekly/monthly frequency; positive amount; start/end date rules; active/cancelled/completed state |
| `recurring_expense_splits` | Per-user share template for a recurring expense | Unique participant per schedule; participant belongs to the schedule's group |
| `settlements` | Transfer between group members | Positive amount; distinct sender and recipient; all parties are group members |
| `invitations` | Group invite lifecycle | Unique SHA-256 token hash; creator is a group member |

## Rules enforced by the service

Some important rules need to inspect multiple rows, so they cannot be expressed
as ordinary row-level constraints. Implement and test them in transactional
service methods:

- An expense must have one or more splits, and split amounts must sum exactly
  to the expense amount at the currency's supported precision.
- Equal and percentage splits must allocate rounding remainders deterministically;
  percentage shares must total 100% within the chosen precision.
- A percentage split must include percentages, while equal and custom splits
  should not rely on them.
- Recurring schedules never affect balances until an active group member confirms
  the due occurrence. A row lock and expected due date prevent duplicate or stale
  confirmations; skipping advances the reminder without creating an expense.
- Monthly schedules retain their original day where possible (for example,
  January 31 -> February 28 -> March 31). Optional end dates are inclusive.
- The creator of a new group must be added as its `OWNER` in the same transaction.
- A user may accept an invitation only if its token is valid, pending, unexpired,
  and (when specified) addressed to that user's email. Acceptance and membership
  creation happen in one transaction.
- Only completed settlements affect balances. The service must set `settled_at`
  when transitioning to `COMPLETED`, and prevent invalid state transitions.
- A member with financial history should not be physically deleted. Mark them
  `LEFT`; retain expenses and settlements for auditability.
- `deleted_at` is a soft-delete marker for expenses. Normal queries exclude
  deleted expenses, while authorized history/audit views may include them.
- Every group-scoped API and AI request must verify active membership before
  loading or returning group data.

Balances are derived from expense shares, payments, and completed settlements;
they are not stored as editable totals. Use `BigDecimal` in Java and avoid
converting money to `double` or `float`.

## Applying the schema

The script creates and selects a database named `fairsplit`. Apply it once using
a MySQL account with permission to create databases and tables. Do not put that
account's password in this repository; use a local secret manager or prompt for
it in the terminal. The local MySQL server was detected during development, but
the current unauthenticated root connection was denied, so the script has not
yet been applied to that server.

For an existing installation, back up the database and apply
[`migrations/001_add_recurring_expenses.sql`](migrations/001_add_recurring_expenses.sql)
once, followed by
[`migrations/002_fix_recurring_expense_currency_type.sql`](migrations/002_fix_recurring_expense_currency_type.sql),
and then
[`migrations/003_add_group_budgets.sql`](migrations/003_add_group_budgets.sql),
and finally
[`migrations/004_add_group_activities.sql`](migrations/004_add_group_activities.sql),
before starting the updated backend. The second migration aligns the currency
column type with Hibernate's `VARCHAR(3)` mapping; the third adds monthly
group budgets and the fourth adds the activity timeline. Hibernate uses
`validate` mode and will report missing tables or mismatched column types rather
than modifying them automatically.