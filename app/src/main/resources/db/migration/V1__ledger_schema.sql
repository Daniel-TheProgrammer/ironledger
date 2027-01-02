-- Ledger core: accounts, journal entries, postings and stored balances.
--
-- History is append-only. A mistake is corrected with a reversing entry, never
-- an edit, and V2 grants the application no way to edit one.

CREATE TABLE account (
  id          uuid PRIMARY KEY,
  owner_id    uuid,
  kind        text NOT NULL CHECK (kind IN ('ASSET', 'LIABILITY', 'REVENUE', 'EXPENSE')),
  currency    char(3) NOT NULL CHECK (currency ~ '^[A-Z]{3}$'),
  status      text NOT NULL DEFAULT 'ACTIVE'
              CHECK (status IN ('ACTIVE', 'FROZEN', 'CLOSED')),
  created_at  timestamptz NOT NULL DEFAULT now(),
  -- Target of the posting foreign key: a posting must be in its account's currency.
  UNIQUE (id, currency)
);

CREATE TABLE journal_entry (
  id          uuid PRIMARY KEY,
  type        text NOT NULL CHECK (type <> ''),
  reference   text NOT NULL CHECK (reference <> ''),
  -- UNIQUE: an entry can be reversed once.
  reverses_id uuid UNIQUE REFERENCES journal_entry (id),
  created_at  timestamptz NOT NULL DEFAULT now(),
  -- Last line of defence against posting the same business event twice.
  UNIQUE (type, reference)
);

CREATE TABLE posting (
  id               bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  journal_entry_id uuid NOT NULL REFERENCES journal_entry (id),
  account_id       uuid NOT NULL,
  currency         char(3) NOT NULL,
  direction        text NOT NULL CHECK (direction IN ('DEBIT', 'CREDIT')),
  amount_minor     bigint NOT NULL CHECK (amount_minor > 0),
  FOREIGN KEY (account_id, currency) REFERENCES account (id, currency)
);

CREATE INDEX posting_journal_entry_id_idx ON posting (journal_entry_id);
CREATE INDEX posting_account_id_idx ON posting (account_id, id);

-- Derived from postings and rebuildable from them. The balance is kept on the
-- account's normal side: credits increase a liability, debits increase an asset.
CREATE TABLE account_balance (
  account_id    uuid PRIMARY KEY REFERENCES account (id),
  balance_minor bigint NOT NULL,
  -- NULL means no floor.
  min_minor     bigint DEFAULT 0,
  CHECK (min_minor IS NULL OR balance_minor >= min_minor)
);

-- The application checks every entry before posting it. This trigger checks
-- again at commit, so a bug in the application cannot corrupt the books.
CREATE FUNCTION assert_entry_balanced() RETURNS trigger
  LANGUAGE plpgsql
  SET search_path = pg_catalog, public
AS $$
DECLARE
  entry uuid;
BEGIN
  IF TG_TABLE_NAME = 'posting' THEN
    entry := NEW.journal_entry_id;
  ELSE
    entry := NEW.id;
  END IF;

  IF (SELECT count(*) FROM posting WHERE journal_entry_id = entry) < 2
     OR EXISTS (
       SELECT 1
         FROM posting
        WHERE journal_entry_id = entry
        GROUP BY currency
       HAVING sum(CASE direction WHEN 'DEBIT' THEN amount_minor ELSE -amount_minor END) <> 0)
  THEN
    RAISE EXCEPTION 'journal entry % is not balanced', entry;
  END IF;

  RETURN NULL;
END
$$;

-- Deferred to commit: the postings of one entry are inserted one by one, and
-- the entry only has to balance once all of them are there.
CREATE CONSTRAINT TRIGGER posting_balanced
  AFTER INSERT ON posting
  DEFERRABLE INITIALLY DEFERRED
  FOR EACH ROW EXECUTE FUNCTION assert_entry_balanced();

-- Catches an entry that is committed with no postings at all.
CREATE CONSTRAINT TRIGGER entry_balanced
  AFTER INSERT ON journal_entry
  DEFERRABLE INITIALLY DEFERRED
  FOR EACH ROW EXECUTE FUNCTION assert_entry_balanced();
