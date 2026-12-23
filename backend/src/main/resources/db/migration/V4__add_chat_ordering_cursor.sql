ALTER TABLE chat_message ADD COLUMN chat_seq BIGINT;
ALTER TABLE chat_message ALTER COLUMN id SET DEFAULT gen_random_uuid();

WITH ranked_messages AS (
    SELECT id, row_number() OVER (PARTITION BY match_id ORDER BY created_at, id)::BIGINT AS chat_seq
    FROM chat_message
)
UPDATE chat_message message
SET chat_seq = ranked_messages.chat_seq
FROM ranked_messages
WHERE ranked_messages.id = message.id;

ALTER TABLE chat_message ALTER COLUMN chat_seq SET NOT NULL;
ALTER TABLE chat_message
    ADD CONSTRAINT uq_chat_message_match_seq UNIQUE (match_id, chat_seq),
    ADD CONSTRAINT ck_chat_message_chat_seq_positive CHECK (chat_seq > 0);

CREATE TABLE chat_match_cursor (
    match_id VARCHAR(80) PRIMARY KEY REFERENCES cricket_match(id) ON DELETE RESTRICT,
    last_seq BIGINT NOT NULL DEFAULT 0 CHECK (last_seq >= 0),
    last_published_seq BIGINT NOT NULL DEFAULT 0 CHECK (last_published_seq >= 0 AND last_published_seq <= last_seq)
);

INSERT INTO chat_match_cursor(match_id, last_seq, last_published_seq)
SELECT match_id, max(chat_seq), max(chat_seq)
FROM chat_message
GROUP BY match_id;

CREATE INDEX ix_chat_message_match_seq_desc ON chat_message(match_id, chat_seq DESC);
