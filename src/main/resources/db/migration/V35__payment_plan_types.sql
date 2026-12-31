-- On their own: Postgres cannot use a new value in the transaction that adds it.
-- Some of the price is paid. Nothing is delivered until all of it is.
ALTER TYPE "order_status" ADD VALUE IF NOT EXISTS 'part_paid';
-- Money held for customers, which is not a sale yet.
ALTER TYPE "ledger_account_type" ADD VALUE IF NOT EXISTS 'liability';
ALTER TYPE "journal_entry_kind" ADD VALUE IF NOT EXISTS 'deposit_release';
ALTER TYPE "journal_entry_kind" ADD VALUE IF NOT EXISTS 'cancellation_fee';
