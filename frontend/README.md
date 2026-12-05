# FairSplit frontend

The React and TypeScript client uses the authenticated REST API in `backend/`.
It keeps the bearer token in memory only, so a page refresh or closed tab
requires signing in again.

## Run locally

1. Start the backend from `backend/` after configuring MySQL and the required
   `FAIRSPLIT_DB_PASSWORD` and `FAIRSPLIT_JWT_SECRET` environment variables.
2. From `frontend/`, install dependencies and start Vite:

   ```powershell
   npm.cmd install
   npm.cmd run dev
   ```

3. Open the local URL printed by Vite. Its development server proxies `/api`
   and `/actuator` requests to `http://localhost:8080`.

Use `npm.cmd run build` for a production build and `npm.cmd run lint` to run
Oxlint.

## Expense browsing

The Expenses tab can search descriptions, categories, payers, currencies, and
amounts. Category, payer, and inclusive date-range filters can be combined or
cleared together.

## Recurring expense reminders

The Expenses tab can create weekly or monthly reminders from an expense template.
Schedules do not add expenses or affect balances automatically. A group member
confirms each due occurrence to create a normal expense, or skips it to advance
the schedule. The creator, owner, or admin can edit or cancel a schedule.
Editing updates the template and future cadence while preserving the current next
due date; each occurrence still requires confirmation before affecting expenses
or balances.

## In-app reminders

The Reminders tab shows due recurring expenses and pending settlements involving
the signed-in member for the selected group. Members can confirm or skip due
occurrences and complete or cancel settlements there. The tab badge counts open
items; reminders are derived from current group data and do not send push or
email notifications.

## Group ownership

The current owner can transfer ownership to another active group member from
the Overview tab. The former owner becomes an admin and can leave afterward if
they have no outstanding balance or pending settlement.

## Group budgets

The Budgets tab shows each currency’s current-month expenses against its
monthly limit. Owners and admins can add, edit, or remove limits; budgets are
informational and never prevent members from recording expenses.

## Group activity

The Activity tab shows the 100 most recent recorded actions in the selected
group, including expense, settlement, budget, membership, invitation, and
recurring-schedule changes.

## Spending reports

The Reports tab summarizes expense totals by category and currency for a chosen
date range, defaulting to the current month. Export CSV downloads the matching
expenses, including payer, split type, and participant shares.

## Invitations

Creating an invitation generates a shareable link. To send emails
automatically, configure the SMTP environment variables documented in
[`../backend/README.md`](../backend/README.md), including
`FAIRSPLIT_EMAIL_ENABLED=true` and `FAIRSPLIT_APP_URL` set to the URL where this
frontend is reachable. Without SMTP configuration, no email is sent; the UI
provides a copyable link and an email draft you can send manually.

The invited person can open the link, sign in with the invited email address,
and accept the invitation.
