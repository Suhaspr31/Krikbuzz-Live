CREATE TABLE app_user (
    id UUID PRIMARY KEY,
    email VARCHAR(320) NOT NULL,
    email_normalized VARCHAR(320) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    display_name VARCHAR(120) NOT NULL,
    role VARCHAR(16) NOT NULL DEFAULT 'FAN',
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_app_user_email_normalized UNIQUE (email_normalized),
    CONSTRAINT ck_app_user_role CHECK (role IN ('FAN', 'ADMIN')),
    CONSTRAINT ck_app_user_email_normalized_lower CHECK (email_normalized = lower(email_normalized))
);
COMMENT ON TABLE app_user IS 'User identity and server-assigned role; no plaintext credentials.';

CREATE TABLE team (
    id UUID PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    short_name VARCHAR(12) NOT NULL,
    CONSTRAINT uq_team_name UNIQUE (name),
    CONSTRAINT uq_team_short_name UNIQUE (short_name)
);

CREATE TABLE player (
    id UUID PRIMARY KEY,
    display_name VARCHAR(120) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE cricket_match (
    id VARCHAR(80) PRIMARY KEY,
    home_team_id UUID NOT NULL REFERENCES team(id) ON DELETE RESTRICT,
    away_team_id UUID NOT NULL REFERENCES team(id) ON DELETE RESTRICT,
    status VARCHAR(20) NOT NULL DEFAULT 'SCHEDULED',
    last_seq BIGINT NOT NULL DEFAULT 0,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_match_teams_distinct CHECK (home_team_id <> away_team_id),
    CONSTRAINT ck_match_status CHECK (status IN ('SCHEDULED', 'LIVE', 'COMPLETE', 'PAUSED')),
    CONSTRAINT ck_match_last_seq_nonnegative CHECK (last_seq >= 0)
);
COMMENT ON COLUMN cricket_match.last_seq IS 'Transactional sequence allocator, retained across all cycles for this match.';

CREATE TABLE match_cycle (
    id UUID PRIMARY KEY,
    match_id VARCHAR(80) NOT NULL REFERENCES cricket_match(id) ON DELETE RESTRICT,
    cycle_number INTEGER NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'READY',
    started_at TIMESTAMPTZ,
    completed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_match_cycle_number UNIQUE (match_id, cycle_number),
    CONSTRAINT uq_cycle_match_id UNIQUE (id, match_id),
    CONSTRAINT ck_cycle_number_positive CHECK (cycle_number > 0),
    CONSTRAINT ck_cycle_status CHECK (status IN ('READY', 'LIVE', 'COMPLETE', 'ABANDONED'))
);
CREATE INDEX ix_match_cycle_match_status ON match_cycle(match_id, status);

CREATE TABLE innings_state (
    id UUID PRIMARY KEY,
    cycle_id UUID NOT NULL REFERENCES match_cycle(id) ON DELETE RESTRICT,
    innings_number SMALLINT NOT NULL,
    batting_team_id UUID NOT NULL REFERENCES team(id) ON DELETE RESTRICT,
    bowling_team_id UUID NOT NULL REFERENCES team(id) ON DELETE RESTRICT,
    status VARCHAR(20) NOT NULL DEFAULT 'READY',
    runs INTEGER NOT NULL DEFAULT 0,
    wickets SMALLINT NOT NULL DEFAULT 0,
    legal_balls INTEGER NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_cycle_innings UNIQUE (cycle_id, innings_number),
    CONSTRAINT uq_innings_id_cycle UNIQUE (id, cycle_id),
    CONSTRAINT ck_innings_number_positive CHECK (innings_number > 0),
    CONSTRAINT ck_innings_teams_distinct CHECK (batting_team_id <> bowling_team_id),
    CONSTRAINT ck_innings_status CHECK (status IN ('READY', 'LIVE', 'COMPLETE', 'DECLARED', 'ABANDONED')),
    CONSTRAINT ck_innings_score_nonnegative CHECK (runs >= 0 AND wickets BETWEEN 0 AND 10 AND legal_balls >= 0)
);

CREATE TABLE match_cycle_player (
    id UUID PRIMARY KEY,
    cycle_id UUID NOT NULL REFERENCES match_cycle(id) ON DELETE RESTRICT,
    player_id UUID NOT NULL REFERENCES player(id) ON DELETE RESTRICT,
    team_id UUID NOT NULL REFERENCES team(id) ON DELETE RESTRICT,
    shirt_number SMALLINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_cycle_player UNIQUE (cycle_id, player_id),
    CONSTRAINT ck_shirt_number_positive CHECK (shirt_number IS NULL OR shirt_number > 0)
);
CREATE INDEX ix_cycle_player_team ON match_cycle_player(cycle_id, team_id);

CREATE TABLE delivery_record (
    id UUID PRIMARY KEY,
    match_id VARCHAR(80) NOT NULL REFERENCES cricket_match(id) ON DELETE RESTRICT,
    cycle_id UUID NOT NULL,
    innings_id UUID NOT NULL,
    seq BIGINT NOT NULL,
    over_number INTEGER NOT NULL,
    delivery_in_over SMALLINT NOT NULL,
    striker_id UUID REFERENCES player(id) ON DELETE RESTRICT,
    non_striker_id UUID REFERENCES player(id) ON DELETE RESTRICT,
    bowler_id UUID REFERENCES player(id) ON DELETE RESTRICT,
    batter_runs SMALLINT NOT NULL DEFAULT 0,
    wide_runs SMALLINT NOT NULL DEFAULT 0,
    no_ball_runs SMALLINT NOT NULL DEFAULT 0,
    bye_runs SMALLINT NOT NULL DEFAULT 0,
    leg_bye_runs SMALLINT NOT NULL DEFAULT 0,
    penalty_runs SMALLINT NOT NULL DEFAULT 0,
    total_runs SMALLINT NOT NULL,
    legal_delivery BOOLEAN NOT NULL,
    wicket BOOLEAN NOT NULL DEFAULT FALSE,
    dismissal_type VARCHAR(32),
    dismissed_player_id UUID REFERENCES player(id) ON DELETE RESTRICT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_delivery_match_seq UNIQUE (match_id, seq),
    CONSTRAINT uq_delivery_cycle_innings_over_ball UNIQUE (innings_id, over_number, delivery_in_over),
    CONSTRAINT fk_delivery_innings_cycle FOREIGN KEY (innings_id, cycle_id) REFERENCES innings_state(id, cycle_id) ON DELETE RESTRICT,
    CONSTRAINT fk_delivery_cycle_match FOREIGN KEY (cycle_id, match_id) REFERENCES match_cycle(id, match_id) ON DELETE RESTRICT,
    CONSTRAINT ck_delivery_seq_positive CHECK (seq > 0),
    CONSTRAINT ck_delivery_coordinates CHECK (over_number >= 0 AND delivery_in_over > 0),
    CONSTRAINT ck_delivery_runs_nonnegative CHECK (batter_runs >= 0 AND wide_runs >= 0 AND no_ball_runs >= 0 AND bye_runs >= 0 AND leg_bye_runs >= 0 AND penalty_runs >= 0),
    CONSTRAINT ck_delivery_total_runs CHECK (total_runs = batter_runs + wide_runs + no_ball_runs + bye_runs + leg_bye_runs + penalty_runs),
    CONSTRAINT ck_delivery_wicket_data CHECK ((wicket AND dismissal_type IS NOT NULL AND dismissed_player_id IS NOT NULL) OR (NOT wicket AND dismissal_type IS NULL AND dismissed_player_id IS NULL)),
    CONSTRAINT ck_delivery_players_distinct CHECK (striker_id IS NULL OR non_striker_id IS NULL OR striker_id <> non_striker_id)
);
CREATE INDEX ix_delivery_innings_over ON delivery_record(innings_id, over_number, seq);
CREATE INDEX ix_delivery_cycle_seq ON delivery_record(cycle_id, seq);
COMMENT ON COLUMN delivery_record.over_number IS 'Zero-based over number within an innings.';
COMMENT ON COLUMN delivery_record.delivery_in_over IS 'One-based physical delivery ordinal; illegal deliveries have an ordinal but do not advance legal-ball state.';

CREATE TABLE match_event_outbox (
    id UUID PRIMARY KEY,
    delivery_id UUID NOT NULL REFERENCES delivery_record(id) ON DELETE RESTRICT,
    match_id VARCHAR(80) NOT NULL,
    seq BIGINT NOT NULL,
    event_type VARCHAR(40) NOT NULL,
    payload JSONB NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    published_at TIMESTAMPTZ,
    attempts INTEGER NOT NULL DEFAULT 0,
    CONSTRAINT uq_outbox_delivery UNIQUE (delivery_id),
    CONSTRAINT uq_outbox_match_seq_type UNIQUE (match_id, seq, event_type),
    CONSTRAINT fk_outbox_delivery_match_seq FOREIGN KEY (match_id, seq) REFERENCES delivery_record(match_id, seq) ON DELETE RESTRICT,
    CONSTRAINT ck_outbox_attempts_nonnegative CHECK (attempts >= 0)
);
CREATE INDEX ix_outbox_unpublished ON match_event_outbox(created_at, id) WHERE published_at IS NULL;

CREATE TABLE prediction (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES app_user(id) ON DELETE RESTRICT,
    match_id VARCHAR(80) NOT NULL REFERENCES cricket_match(id) ON DELETE RESTRICT,
    cycle_id UUID NOT NULL REFERENCES match_cycle(id) ON DELETE RESTRICT,
    innings_id UUID NOT NULL REFERENCES innings_state(id) ON DELETE RESTRICT,
    target_over INTEGER NOT NULL,
    bucket VARCHAR(8) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_prediction_user_over UNIQUE (user_id, cycle_id, innings_id, target_over),
    CONSTRAINT ck_prediction_over_nonnegative CHECK (target_over >= 0),
    CONSTRAINT ck_prediction_bucket CHECK (bucket IN ('0-5', '6-10', '11+')),
    CONSTRAINT fk_prediction_cycle_match FOREIGN KEY (cycle_id, match_id) REFERENCES match_cycle(id, match_id) ON DELETE RESTRICT,
    CONSTRAINT fk_prediction_innings_cycle FOREIGN KEY (innings_id, cycle_id) REFERENCES innings_state(id, cycle_id) ON DELETE RESTRICT
);
CREATE INDEX ix_prediction_over ON prediction(cycle_id, innings_id, target_over);

CREATE TABLE prediction_award (
    id UUID PRIMARY KEY,
    prediction_id UUID NOT NULL REFERENCES prediction(id) ON DELETE RESTRICT,
    points SMALLINT NOT NULL,
    actual_bucket VARCHAR(8) NOT NULL,
    settled_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_prediction_award_prediction UNIQUE (prediction_id),
    CONSTRAINT ck_prediction_award_points CHECK (points IN (0, 3, 10)),
    CONSTRAINT ck_prediction_award_bucket CHECK (actual_bucket IN ('0-5', '6-10', '11+'))
);

CREATE TABLE chat_message (
    id UUID PRIMARY KEY,
    match_id VARCHAR(80) NOT NULL REFERENCES cricket_match(id) ON DELETE RESTRICT,
    cycle_id UUID NOT NULL REFERENCES match_cycle(id) ON DELETE RESTRICT,
    user_id UUID NOT NULL REFERENCES app_user(id) ON DELETE RESTRICT,
    text VARCHAR(1000) NOT NULL,
    moderation_status VARCHAR(20) NOT NULL,
    moderation_provider VARCHAR(80),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_chat_text_nonblank CHECK (length(trim(text)) > 0),
    CONSTRAINT ck_chat_moderation_status CHECK (moderation_status IN ('PENDING', 'APPROVED', 'REJECTED', 'UNAVAILABLE')),
    CONSTRAINT fk_chat_cycle_match FOREIGN KEY (cycle_id, match_id) REFERENCES match_cycle(id, match_id) ON DELETE RESTRICT
);
CREATE INDEX ix_chat_match_time ON chat_message(match_id, created_at DESC);
CREATE INDEX ix_chat_user_time ON chat_message(user_id, created_at DESC);

CREATE TABLE ai_commentary (
    delivery_id UUID PRIMARY KEY REFERENCES delivery_record(id) ON DELETE RESTRICT,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    commentary TEXT,
    provider VARCHAR(80),
    model VARCHAR(120),
    error_code VARCHAR(80),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_commentary_status CHECK (status IN ('PENDING', 'READY', 'FAILED')),
    CONSTRAINT ck_commentary_content CHECK ((status = 'READY' AND commentary IS NOT NULL) OR status <> 'READY')
);
CREATE INDEX ix_commentary_status_time ON ai_commentary(status, created_at);
