-- Runs once, as the superuser, when the database is first created.
--
-- Two roles, so that the running application cannot change the schema or
-- rewrite ledger history:
--
--   ironledger_migrator  owns the database and its tables; used only to run migrations
--   ironledger_app       what the application connects as; gets table privileges from
--                        the migrations and nothing else
--
-- Passwords are read from files, so they never appear in this script, in an
-- environment variable or on a command line.

\set migrator_password `cat /run/secrets/postgres/migrator.password`
\set app_password `cat /run/secrets/postgres/app.password`

CREATE ROLE ironledger_migrator LOGIN
  NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS
  PASSWORD :'migrator_password';

CREATE ROLE ironledger_app LOGIN
  NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS
  PASSWORD :'app_password';

-- The database owner may create objects in the public schema. Nobody else can.
ALTER DATABASE :"DBNAME" OWNER TO ironledger_migrator;

REVOKE ALL ON DATABASE :"DBNAME" FROM PUBLIC;
GRANT CONNECT ON DATABASE :"DBNAME" TO ironledger_app;
