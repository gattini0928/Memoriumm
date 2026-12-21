ALTER TABLE memory_tags
    DROP CONSTRAINT memory_tags_tag_id_fkey,
    ADD CONSTRAINT memory_tags_tag_id_fkey
        FOREIGN KEY (tag_id)
        REFERENCES tags(id) ON DELETE CASCADE;