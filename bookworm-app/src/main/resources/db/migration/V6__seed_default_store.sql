-- V6: the default store and its policy. The API prices and ships everything against the first ACTIVE store (by code),
-- so without one every request that needs a currency, including browsing books, fails.
INSERT INTO store.store (code, name, default_currency_id)
SELECT 'BOOKWORM', 'Book Worm', c.id
FROM ref.currency c
WHERE c.code = 'INR' AND NOT c.is_deleted;

INSERT INTO store.store_policy (store_id, effective_from, return_allowed, return_window_days)
SELECT s.id, DATE '2000-01-01', true, 30
FROM store.store s
WHERE s.code = 'BOOKWORM' AND NOT s.is_deleted;
