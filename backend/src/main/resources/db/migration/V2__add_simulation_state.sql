ALTER TABLE innings_state
    ADD COLUMN striker_slot SMALLINT NOT NULL DEFAULT 0,
    ADD COLUMN non_striker_slot SMALLINT NOT NULL DEFAULT 1,
    ADD COLUMN next_batter_slot SMALLINT NOT NULL DEFAULT 2,
    ADD CONSTRAINT ck_innings_batting_slots CHECK (
        striker_slot >= 0 AND non_striker_slot >= 0 AND next_batter_slot >= 0 AND striker_slot <> non_striker_slot
    );

CREATE TABLE simulator_lease (
    match_id VARCHAR(80) PRIMARY KEY REFERENCES cricket_match(id) ON DELETE RESTRICT,
    owner_id UUID NOT NULL,
    lease_until TIMESTAMPTZ NOT NULL,
    generation BIGINT NOT NULL DEFAULT 1,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_simulator_lease_generation CHECK (generation > 0)
);
COMMENT ON TABLE simulator_lease IS 'Fenced ownership lease for automatic simulation; acquisition occurs in the delivery transaction.';
