-- What each account's balance should be, worked out from its postings alone.
--
-- This is the single definition of how postings become a balance. The balance
-- rebuild and the invariant checker both read it, and compare it with the
-- stored value in account_balance.

CREATE VIEW computed_balance WITH (security_invoker = true) AS
SELECT a.id AS account_id,
       COALESCE(
         sum(CASE WHEN p.direction = side.normal THEN p.amount_minor ELSE -p.amount_minor END),
         0)::bigint AS balance_minor
  FROM account a
 CROSS JOIN LATERAL (
         -- Debits increase assets and expenses. Credits increase liabilities and revenue.
         SELECT CASE WHEN a.kind IN ('ASSET', 'EXPENSE') THEN 'DEBIT' ELSE 'CREDIT' END AS normal
       ) side
  LEFT JOIN posting p ON p.account_id = a.id
 GROUP BY a.id, side.normal;

GRANT SELECT ON computed_balance TO ironledger_app;
