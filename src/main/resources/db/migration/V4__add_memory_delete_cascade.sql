ALTER TABLE user_favorites
    DROP CONSTRAINT user_favorites_memory_id_fkey,
    ADD CONSTRAINT user_favorites_memory_id_fkey
        FOREIGN KEY (memory_id)
        REFERENCES memories(uuid) ON DELETE CASCADE;

ALTER TABLE memory_likes
    DROP CONSTRAINT memory_likes_memory_id_fkey,
    ADD CONSTRAINT memory_likes_memory_id_fkey
        FOREIGN KEY (memory_id)
        REFERENCES memories(uuid) ON DELETE CASCADE;

ALTER TABLE memory_autumn_hypes
    DROP CONSTRAINT memory_autumn_hypes_memory_id_fkey,
    ADD CONSTRAINT memory_autumn_hypes_memory_id_fkey
        FOREIGN KEY (memory_id)
        REFERENCES memories(uuid) ON DELETE CASCADE;

ALTER TABLE memory_tags
    DROP CONSTRAINT memory_tags_memory_id_fkey,
    ADD CONSTRAINT memory_tags_memory_id_fkey
        FOREIGN KEY (memory_id)
        REFERENCES memories(uuid) ON DELETE CASCADE;

ALTER TABLE comments
    DROP CONSTRAINT comments_memory_id_fkey,
    ADD CONSTRAINT comments_memory_id_fkey
        FOREIGN KEY (memory_id)
        REFERENCES memories(uuid) ON DELETE CASCADE;