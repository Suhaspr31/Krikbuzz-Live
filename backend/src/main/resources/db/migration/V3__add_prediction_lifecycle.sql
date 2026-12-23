ALTER TABLE prediction
    ADD COLUMN state VARCHAR(16) NOT NULL DEFAULT 'OPEN';

UPDATE prediction p
SET state = 'SETTLED'
WHERE EXISTS (
    SELECT 1
    FROM prediction_award a
    WHERE a.prediction_id = p.id
);

ALTER TABLE prediction
    ADD CONSTRAINT ck_prediction_state CHECK (state IN ('OPEN', 'SETTLED', 'VOID'));

CREATE INDEX ix_prediction_open_innings_over
    ON prediction (innings_id, target_over)
    WHERE state = 'OPEN';
