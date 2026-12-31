-- GZ-16: Paystack's fee is booked with the payment instead of waiting for the payout.
ALTER TYPE "journal_entry_kind" ADD VALUE IF NOT EXISTS 'paystack_fee';
-- What Paystack says it charged. Null until Paystack has told us, so earlier payments are looked up by the settlement sync.
ALTER TABLE orders ADD COLUMN paystack_fee_kobo integer CHECK (paystack_fee_kobo >= 0);
