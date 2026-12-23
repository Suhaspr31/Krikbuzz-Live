package com.krikbuzz.live.match;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** Idempotently seeds the demo identities only; scoring remains in the simulator pipeline. */
@Component
public class DemoMatchBootstrap implements ApplicationRunner {
    public static final UUID HOME_ID = UUID.nameUUIDFromBytes("krikbuzz-demo-home".getBytes(StandardCharsets.UTF_8));
    public static final UUID AWAY_ID = UUID.nameUUIDFromBytes("krikbuzz-demo-away".getBytes(StandardCharsets.UTF_8));
    private static final UUID CYCLE_ONE = UUID.nameUUIDFromBytes("krikbuzz-demo-cycle-1".getBytes(StandardCharsets.UTF_8));
    private static final UUID INNINGS_ONE = UUID.nameUUIDFromBytes("krikbuzz-demo-cycle-1-innings-1".getBytes(StandardCharsets.UTF_8));
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private volatile boolean complete;
    public DemoMatchBootstrap(JdbcTemplate jdbc, TransactionTemplate transactions) { this.jdbc = jdbc; this.transactions = transactions; }

    @Override
    public void run(ApplicationArguments args) {
        // executeWithoutResult returns only after commit, so the scheduler cannot observe partial seed data.
        transactions.executeWithoutResult(status -> seedDemo());
        complete = true;
    }

    public boolean isComplete() { return complete; }

    private void seedDemo() {
        jdbc.update("insert into team(id,name,short_name) values (?,?,?) on conflict do nothing", HOME_ID, "Krikbuzz Strikers", "KSTR");
        jdbc.update("insert into team(id,name,short_name) values (?,?,?) on conflict do nothing", AWAY_ID, "Krikbuzz Challengers", "KCHA");
        jdbc.update("insert into cricket_match(id,home_team_id,away_team_id,status) values ('demo',?,?, 'SCHEDULED') on conflict(id) do nothing", HOME_ID, AWAY_ID);
        jdbc.update("insert into match_cycle(id,match_id,cycle_number,status) values (?, 'demo',1,'READY') on conflict(match_id,cycle_number) do nothing", CYCLE_ONE);
        jdbc.update("insert into innings_state(id,cycle_id,innings_number,batting_team_id,bowling_team_id,status) values (?, ?,1,?,?,'READY') on conflict(cycle_id,innings_number) do nothing", INNINGS_ONE, CYCLE_ONE, HOME_ID, AWAY_ID);
        addRoster(CYCLE_ONE, HOME_ID, "Striker");
        addRoster(CYCLE_ONE, AWAY_ID, "Challenger");
    }

    public void addRoster(UUID cycleId, UUID teamId, String label) {
        for (short slot = 0; slot < 11; slot++) {
            UUID playerId = UUID.nameUUIDFromBytes((cycleId + ":" + teamId + ":" + slot).getBytes(StandardCharsets.UTF_8));
            jdbc.update("insert into player(id,display_name) values (?,?) on conflict(id) do nothing", playerId, label + " " + (slot + 1));
            jdbc.update("insert into match_cycle_player(id,cycle_id,player_id,team_id,shirt_number) values (?,?,?,?,?) on conflict(cycle_id,player_id) do nothing",
                    UUID.nameUUIDFromBytes((cycleId + ":player:" + playerId).getBytes(StandardCharsets.UTF_8)), cycleId, playerId, teamId, (short)(slot + 1));
        }
    }
}
