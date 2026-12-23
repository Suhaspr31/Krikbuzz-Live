# Database Design

**Engine:** PostgreSQL 17. KL-003 adds Flyway migration `V1__create_cricket_domain_schema.sql`; Hibernate runs in `validate` mode and never creates or mutates schema.

```mermaid
erDiagram
  app_user ||--o{ prediction : submits
  match ||--o{ innings_state : contains
  match ||--o{ delivery : records
  match ||--o{ event_outbox : emits
  app_user ||--o{ chat_message : writes
  match ||--o{ chat_message : has
  app_user ||--o{ prediction_award : receives
  prediction ||--o| prediction_award : settles
  match ||--o{ prediction : offers
  match ||--o{ simulator_lease : leased_by
  match ||--o{ ai_commentary : annotates
```

## Tables and constraints

| Table | Key fields and constraints |
|---|---|
| `app_user` | `id UUID PK`, `email CITEXT UNIQUE NOT NULL`, `password_hash`, `display_name`, `role` constrained to FAN/ADMIN, timestamps. Never persist plaintext password or bearer token. |
| `match` | `id TEXT PK` (supports `demo`), status, home/away labels, `last_seq BIGINT NOT NULL DEFAULT 0 CHECK >=0`, current innings/over state and timestamps. Row lock is sequence allocator. |
| `innings_state` | `match_id FK`, innings number, batting team, runs, wickets, legal balls, status; PK `(match_id, innings_no)`; checks nonnegative and wickets within configured rules. |
| `delivery` | `match_id FK`, `seq BIGINT`, innings, over number, legal-ball index nullable for illegal ball, batter/bowler IDs or labels, batter runs, extras breakdown, wicket flag/type, total runs, legal flag, created time; PK `(match_id, seq)`. Check nonnegative components and `total_runs` consistency. |
| `event_outbox` | `id BIGSERIAL PK`, match/seq FK to delivery, event type/payload, created/published timestamps, attempts; UNIQUE `(match_id, seq, event_type)`. Payload can be reconstructed from delivery. |
| `prediction` | `id UUID PK`, `user_id`, `match_id`, `cycle_id`, `innings_id`, zero-based `target_over`, bucket (`0-5`, `6-10`, `11+`), `created_at`, lifecycle `state` (`OPEN`, `SETTLED`, `VOID`); UNIQUE `(user_id, cycle_id, innings_id, target_over)`. Cycle/match and innings/cycle composite FKs prevent cross-cycle prediction records. |
| `prediction_award` | `id UUID PK`, unique `prediction_id` FK, points CHECK in `(0,3,10)`, actual bucket, settled time. One durable award per prediction; this is the leaderboard points ledger. |
| `chat_message` | `id UUID PK`, match/user FKs, text length constraint, moderation status/provider metadata, created time. Persist only accepted messages; avoid storing sensitive moderation content unnecessarily. |
| `ai_commentary` | delivery composite FK, status, text, provider/model, timestamps/error code; PK `(match_id, seq)` so one result slot per delivery. |
| `simulator_lease` | match PK/FK, owner UUID, generation bigint, lease expiry, cycle marker. Updates use compare-and-set/fencing. |

## Indexes

- `delivery(match_id, seq)` primary key supports ordered replay; optionally `(match_id, innings_no, over_no, seq)` for over aggregation.
- `event_outbox(published_at, id)` partial index where unpublished, for relay polling.
- `prediction(cycle_id, innings_id, target_over)` for settlement; V3 adds a partial `(innings_id,target_over)` index for open predictions.
- Existing prediction/award unique constraints support idempotent settlement and grouped leaderboard aggregation by match/user.
- `chat_message(match_id, created_at DESC)` for recent chat; `(user_id, created_at DESC)` for rate-limit audit if persisted limiter is selected.
- `ai_commentary(status, created_at)` for pending jobs.

KL-003 V1 already created `prediction` and `prediction_award`; KL-007 reuses them. V3 adds prediction lifecycle state and the partial open-prediction index. No duplicate prediction or points table was introduced. Match ID accepts `demo`; each cycle has a UUID identity and match-local cycle number. Delivery sequence is unique per match and `cricket_match.last_seq` is never reset between cycles.

Delivery coordinates use zero-based `over_number` and one-based physical `delivery_in_over`. Physical ordinal advances for every delivery, while `innings_state.legal_balls` advances only for legal deliveries. `total_runs` is constrained to batter runs plus supported extras. The scorecard can be reconstructed from ordered delivery rows; innings state is the transactionally maintained current aggregate.

## Transactions and semantics

Scoring transaction locks match row, allocates sequence, inserts delivery, advances score/innings state, inserts outbox, commits. All changes roll back together. Outbox relay sends after commit and marks published; crash after send before mark can duplicate, so consumers deduplicate by sequence. Replay reads committed delivery rows ordered by sequence. Email normalization must be consistent with CITEXT or application canonicalization.

Prediction locking races with first delivery: submit and scoring both lock the `cricket_match` row, then the submit path checks for a persisted row in the target innings/over. The winner of the PostgreSQL lock determines the order; an accepted prediction commits before scoring, while an already committed first delivery causes `409`. Settlement reads `sum(total_runs)` including extras and counts six legal deliveries for a normal over. A started partial final over settles at terminal innings state; predictions for later overs with no delivery become VOID. Award insert and state transition are transactional; the award uniqueness constraint prevents duplicate points. Leaderboards sum awards and order by points descending, earliest positive award time, then user UUID.

## Cricket rule assumptions needing confirmation

Wides and no-balls add extras and do not increment legal-ball count; byes/leg-byes are legal deliveries absent another illegal condition. A wicket on a no-ball is restricted by wicket type; run-out can occur. Over number derives from `legal_balls / 6`, while display ball from remainder; illegal deliveries do not advance it. Total runs include batter runs plus extras exactly once. Document treatment of penalty runs, retired hurt, innings declarations, and over-ending boundaries before feature implementation. Sequence remains monotonic across innings and simulated cycles.

KL-002 selects simplified T20 rules with strike rotation, legal/illegal delivery handling, wides, no-balls, wickets and extras. Prediction buckets count total team runs in the over, including extras. Detailed uncommon cases remain a KL-003+ rules decision.

## Implemented transaction foundation

`MatchSequenceAllocator` locks a match row with `PESSIMISTIC_WRITE`, increments `last_seq`, and flushes within one transaction. `DeliveryPersistenceService` performs the same lock/allocation path, updates the innings aggregate, inserts a delivery and its JSONB outbox row before commit. An outbox persistence error rolls the whole unit back, including the increment. This ticket does not publish events. Outbox consumers must publish only committed rows and tolerate relay duplicates.

Email normalization is stored separately and uniquely indexed using Java `Locale.ROOT` lowercasing. Timestamps use Java `Instant`/PostgreSQL `TIMESTAMPTZ`; Hibernate JDBC and Hikari sessions are configured for UTC, and application startup sets the JVM default to UTC. PostgreSQL integration tests use isolated PostgreSQL 17 Testcontainers; this run lacked Docker access, so relational integration cases were skipped.
