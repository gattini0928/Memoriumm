ALTER TABLE user_followers
    DROP CONSTRAINT user_followers_following_id_fkey,
    ADD CONSTRAINT user_followers_following_id_fkey
        FOREIGN KEY (following_id)
        REFERENCES users(uuid) ON DELETE CASCADE;

ALTER TABLE user_followers
    DROP CONSTRAINT user_followers_follower_id_fkey,
    ADD CONSTRAINT user_followers_follower_id_fkey
        FOREIGN KEY (follower_id)
        REFERENCES users(uuid) ON DELETE CASCADE;

ALTER TABLE memories
    DROP CONSTRAINT memories_user_id_fkey,
    ADD CONSTRAINT memories_user_id_fkey
        FOREIGN KEY (user_id)
        REFERENCES users(uuid) ON DELETE CASCADE;

ALTER TABLE user_favorites
    DROP CONSTRAINT user_favorites_user_id_fkey,
    ADD CONSTRAINT user_favorites_user_id_fkey
        FOREIGN KEY (user_id)
        REFERENCES users(uuid) ON DELETE CASCADE;

ALTER TABLE memory_likes
    DROP CONSTRAINT memory_likes_user_id_fkey,
    ADD CONSTRAINT memory_likes_user_id_fkey
        FOREIGN KEY (user_id)
        REFERENCES users(uuid) ON DELETE CASCADE;

ALTER TABLE memory_autumn_hypes
    DROP CONSTRAINT memory_autumn_hypes_user_id_fkey,
    ADD CONSTRAINT memory_autumn_hypes_user_id_fkey
        FOREIGN KEY (user_id)
        REFERENCES users(uuid) ON DELETE CASCADE;

ALTER TABLE tags
    DROP CONSTRAINT tags_user_id_fkey,
    ADD CONSTRAINT tags_user_id_fkey
        FOREIGN KEY (user_id)
        REFERENCES users(uuid) ON DELETE CASCADE;

ALTER TABLE comments
    DROP CONSTRAINT comments_user_id_fkey,
    ADD CONSTRAINT comments_user_id_fkey
        FOREIGN KEY (user_id)
        REFERENCES users(uuid) ON DELETE CASCADE;

ALTER TABLE follow_requests
    DROP CONSTRAINT follow_requests_requester_id_fkey,
    ADD CONSTRAINT follow_requests_requester_id_fkey
        FOREIGN KEY (requester_id)
        REFERENCES users(uuid) ON DELETE CASCADE;

ALTER TABLE follow_requests
    DROP CONSTRAINT follow_requests_recipient_id_fkey,
    ADD CONSTRAINT follow_requests_recipient_id_fkey
        FOREIGN KEY (recipient_id)
        REFERENCES users(uuid) ON DELETE CASCADE;