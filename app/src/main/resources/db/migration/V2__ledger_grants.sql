-- What the running application may do to the ledger.
--
-- It can add history and never change it: no UPDATE, DELETE or TRUNCATE on
-- journal_entry or posting. That holds even if an attacker finds SQL injection,
-- because the application's role owns no tables and is neither SUPERUSER nor
-- BYPASSRLS. The role itself is created with the database; see
-- deploy/postgres/init/10-roles.sql.

GRANT SELECT, INSERT ON account, journal_entry, posting TO ironledger_app;
GRANT UPDATE (status) ON account TO ironledger_app;
GRANT SELECT, INSERT, UPDATE ON account_balance TO ironledger_app;
