-- GZ-15: Paystack takes refunds out of the money it still holds for us, so they come off 1100 Paystack clearing.
-- Earlier ones were credited to 1200 Bank and cash. Each gets one adjusting entry, and the original stays as it was.
-- Safe to run again: the reference is unique, and lines are only written for entries inserted here.
WITH wrong AS (
  SELECT j.id, j.reference, r.id AS refund_id, r.order_id, sum(l.credit_kobo - l.debit_kobo)::int AS kobo
  FROM order_refunds r
  JOIN journal_entries j ON j.id = r.journal_entry_id
  JOIN journal_lines l ON l.entry_id = j.id
  JOIN ledger_accounts a ON a.id = l.account_id AND a.code = '1200'
  WHERE r.method = 'paystack' AND j.kind = 'order_refund'
  GROUP BY j.id, j.reference, r.id, r.order_id
  HAVING sum(l.credit_kobo - l.debit_kobo) > 0
), adjusted AS (
  INSERT INTO journal_entries (id, reference, kind, description, metadata)
  SELECT gen_random_uuid()::text, 'refund-correction:' || refund_id, 'ledger_adjustment',
    'Paystack refund moved from bank to Paystack clearing, order ' || left(order_id, 8),
    jsonb_build_object('orderId', order_id, 'refundId', refund_id, 'correctsReference', reference)
  FROM wrong
  ON CONFLICT (reference) DO NOTHING
  RETURNING id, reference
)
INSERT INTO journal_lines (id, entry_id, account_id, debit_kobo, credit_kobo)
SELECT gen_random_uuid()::text, adjusted.id, a.id,
  CASE a.code WHEN '1200' THEN wrong.kobo ELSE 0 END,
  CASE a.code WHEN '1100' THEN wrong.kobo ELSE 0 END
FROM adjusted
JOIN wrong ON adjusted.reference = 'refund-correction:' || wrong.refund_id
JOIN ledger_accounts a ON a.code IN ('1100', '1200');
