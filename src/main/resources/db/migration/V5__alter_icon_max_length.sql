ALTER TABLE tags
ALTER COLUMN icon TYPE VARCHAR(50);

INSERT INTO tags (name, icon, visibility, user_id)
VALUES
    ('Amor', 'heart', 'DEFAULT', NULL),
    ('Outono', 'leaf', 'DEFAULT', NULL),
    ('Música', 'music', 'DEFAULT', NULL),
    ('Viagens', 'plane', 'DEFAULT', NULL),
    ('Noite', 'moon', 'DEFAULT', NULL),
    ('Fotografia', 'camera', 'DEFAULT', NULL),
    ('Inverno', 'snowflake', 'DEFAULT', NULL),
    ('Cotidiano', 'coffee', 'DEFAULT', NULL),
    ('Girassol', 'flower-2', 'DEFAULT', NULL);