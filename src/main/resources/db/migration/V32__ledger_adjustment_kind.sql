-- On its own because Postgres cannot use a new enum value in the transaction that adds it.
ALTER TYPE "journal_entry_kind" ADD VALUE IF NOT EXISTS 'ledger_adjustment';
