-- V3: the nine books of the storefront wireframe, with their editions, INR prices and categories.
--
-- Authors and publishers are seeded by V4 and V5, as the migration order requires, but catalog.book.publisher_id is
-- NOT NULL. The constraint is lifted here and restored by V5 once every book has its publisher.
ALTER TABLE catalog.book ALTER COLUMN publisher_id DROP NOT NULL;

INSERT INTO catalog.book (title, slug, description, status, published_at) VALUES
    ('The Art of Focus',     'the-art-of-focus',     'Practical guide to mastering focus & boosting productivity every day.',       'PUBLISHED', now()),
    ('The Art of Learning',  'the-art-of-learning',  'Master the mindset and methods for effective lifelong learning.',             'PUBLISHED', now()),
    ('The Path to Success',  'the-path-to-success',  'A practical guide to achieving goals with clarity and confidence.',           'PUBLISHED', now()),
    ('The Midnight Hour',    'the-midnight-hour',    'Haunting tale of a man''s journey & the shadows of a forgotten past.',        'PUBLISHED', now()),
    ('Beneath the Stars',    'beneath-the-stars',    'A heartwarming tale, where two souls discover who you need.',                 'PUBLISHED', now()),
    ('The Final Frontier',   'the-final-frontier',   'A mission to space secrets to change humanity forever.',                      'PUBLISHED', now()),
    ('Joy of Minimalism',    'joy-of-minimalism',    'Declutter your life to uncover peace, clarity, and joy.',                     'PUBLISHED', now()),
    ('The Vanishing House',  'the-vanishing-house',  'A chilling mystery unfolds within a house that disappears.',                  'PUBLISHED', now()),
    ('The Lost Kitten',      'the-lost-kitten',      'A heartwarming tale of courage, friendship, and feline adventure.',           'PUBLISHED', now());

-- One English edition per book. Weights are estimates for shipping rates; the eBook has none.
INSERT INTO catalog.edition (book_id, format_id, language_id, isbn13, weight_grams)
SELECT b.id, f.id, l.id, v.isbn13, v.weight_grams
FROM (VALUES
    ('the-art-of-focus',    'PAPERBACK', '9789300010018', 300),
    ('the-art-of-learning', 'PAPERBACK', '9789300010025', 300),
    ('the-path-to-success', 'PAPERBACK', '9789300010032', 300),
    ('the-midnight-hour',   'PAPERBACK', '9789300010049', 300),
    ('beneath-the-stars',   'HARDCOVER', '9789300010056', 600),
    ('the-final-frontier',  'PAPERBACK', '9789300010063', 300),
    ('joy-of-minimalism',   'PAPERBACK', '9789300010070', 300),
    ('the-vanishing-house', 'EBOOK',     '9789300010087', NULL),
    ('the-lost-kitten',     'HARDCOVER', '9789300010094', 600)
) AS v(book_slug, format_code, isbn13, weight_grams)
JOIN catalog.book b ON b.slug = v.book_slug AND NOT b.is_deleted
JOIN ref.book_format f ON f.code = v.format_code AND NOT f.is_deleted
JOIN ref.language l ON l.iso_code = 'en' AND NOT l.is_deleted;

INSERT INTO catalog.edition_price (edition_id, currency_id, amount)
SELECT e.id, c.id, v.amount
FROM (VALUES
    ('9789300010018', 399.00),
    ('9789300010025', 259.00),
    ('9789300010032', 359.00),
    ('9789300010049', 299.00),
    ('9789300010056', 499.00),
    ('9789300010063', 359.00),
    ('9789300010070', 149.00),
    ('9789300010087',  99.00),
    ('9789300010094', 339.00)
) AS v(isbn13, amount)
JOIN catalog.edition e ON e.isbn13 = v.isbn13 AND NOT e.is_deleted
JOIN ref.currency c ON c.code = 'INR' AND NOT c.is_deleted;

-- Exactly one primary category per book.
INSERT INTO catalog.book_category (book_id, category_id, is_primary)
SELECT b.id, c.id, v.is_primary
FROM (VALUES
    ('the-art-of-focus',    'non-fiction', false), ('the-art-of-focus',    'self-help',  true),
    ('the-art-of-learning', 'non-fiction', false), ('the-art-of-learning', 'self-help',  true),
    ('the-path-to-success', 'non-fiction', false), ('the-path-to-success', 'self-help',  true),
    ('the-midnight-hour',   'fiction',     false), ('the-midnight-hour',   'thriller',   true),  ('the-midnight-hour', 'horror', false),
    ('beneath-the-stars',   'fiction',     false), ('beneath-the-stars',   'love',       true),  ('beneath-the-stars', 'drama',  false),
    ('the-final-frontier',  'fiction',     false), ('the-final-frontier',  'thriller',   true),
    ('joy-of-minimalism',   'non-fiction', false), ('joy-of-minimalism',   'self-help',  true),
    ('the-vanishing-house', 'fiction',     false), ('the-vanishing-house', 'horror',     true),
    ('the-lost-kitten',     'fiction',     false), ('the-lost-kitten',     'childrens',  true)
) AS v(book_slug, category_slug, is_primary)
JOIN catalog.book b ON b.slug = v.book_slug AND NOT b.is_deleted
JOIN catalog.category c ON c.slug = v.category_slug AND NOT c.is_deleted;
