-- V5: publishers (fictitious: the wireframe shows none), their books, and the NOT NULL on book.publisher_id that
-- V3 lifted.
INSERT INTO catalog.publisher (name, slug, description) VALUES
    ('Lighthouse Press',       'lighthouse-press',       'Self-help and personal development.'),
    ('Northwind Books',        'northwind-books',        'Fiction: thrillers, romance and science fiction.'),
    ('Paper Kite Publishing',  'paper-kite-publishing',  'Horror, mystery and children''s books.');

UPDATE catalog.book b
SET publisher_id = p.id
FROM (VALUES
    ('the-art-of-focus',    'lighthouse-press'),
    ('the-art-of-learning', 'lighthouse-press'),
    ('the-path-to-success', 'lighthouse-press'),
    ('joy-of-minimalism',   'lighthouse-press'),
    ('the-midnight-hour',   'northwind-books'),
    ('beneath-the-stars',   'northwind-books'),
    ('the-final-frontier',  'northwind-books'),
    ('the-vanishing-house', 'paper-kite-publishing'),
    ('the-lost-kitten',     'paper-kite-publishing')
) AS v(book_slug, publisher_slug)
JOIN catalog.publisher p ON p.slug = v.publisher_slug AND NOT p.is_deleted
WHERE b.slug = v.book_slug AND NOT b.is_deleted;

-- Fails the migration if any book is left without a publisher.
ALTER TABLE catalog.book ALTER COLUMN publisher_id SET NOT NULL;
