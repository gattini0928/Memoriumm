CREATE TABLE follow_requests (
    uuid UUID PRIMARY KEY,
    requester_id UUID NOT NULL REFERENCES users(uuid),
    recipient_id UUID NOT NULL REFERENCES users(uuid),
    created_at TIMESTAMP NOT NULL,

    CONSTRAINT uk_follow_request
        UNIQUE (requester_id, recipient_id),

    CONSTRAINT chk_follow_request
        CHECK (requester_id <> recipient_id)
);