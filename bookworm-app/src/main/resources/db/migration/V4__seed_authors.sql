-- V4: the authors of the wireframe books, and the book-author links (one author per book, in position 1).
INSERT INTO catalog.author (display_name, slug) VALUES
    ('Arjun Patel',    'arjun-patel'),
    ('Raj Patel',      'raj-patel'),
    ('James Wright',   'james-wright'),
    ('James Adams',    'james-adams'),
    ('Jessica Martin', 'jessica-martin'),
    ('Laura Mitchell', 'laura-mitchell'),
    ('Daniel Reed',    'daniel-reed'),
    ('Clara Nelson',   'clara-nelson'),
    ('Emily Parker',   'emily-parker');

INSERT INTO catalog.book_author (book_id, author_id, author_order)
SELECT b.id, a.id, 1
FROM (VALUES
    ('the-art-of-focus',    'arjun-patel'),
    ('the-art-of-learning', 'raj-patel'),
    ('the-path-to-success', 'james-wright'),
    ('the-midnight-hour',   'james-adams'),
    ('beneath-the-stars',   'jessica-martin'),
    ('the-final-frontier',  'laura-mitchell'),
    ('joy-of-minimalism',   'daniel-reed'),
    ('the-vanishing-house', 'clara-nelson'),
    ('the-lost-kitten',     'emily-parker')
) AS v(book_slug, author_slug)
JOIN catalog.book b ON b.slug = v.book_slug AND NOT b.is_deleted
JOIN catalog.author a ON a.slug = v.author_slug AND NOT a.is_deleted;
