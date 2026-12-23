package com.krikbuzz.live.ai;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.UUID;

@Service
public class DeliveryContextBuilder {
    private final JdbcTemplate jdbc;
    public DeliveryContextBuilder(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Transactional(readOnly = true)
    public DeliveryContext byId(UUID deliveryId) {
        return jdbc.queryForObject("select d.id,d.seq,c.cycle_number,i.innings_number,d.over_number,d.delivery_in_over,d.total_runs,d.batter_runs,d.legal_delivery,d.wicket,d.dismissal_type,d.created_at, " +
                        "(select count(*) from delivery_record prior where prior.innings_id=d.innings_id and prior.seq<=d.seq and prior.legal_delivery) legal_balls " +
                        "from delivery_record d join match_cycle c on c.id=d.cycle_id join innings_state i on i.id=d.innings_id where d.id=?",
                (rs, row) -> new DeliveryContext(rs.getObject("id", UUID.class), rs.getLong("seq"), rs.getInt("cycle_number"),
                        rs.getInt("innings_number"), rs.getInt("over_number"), rs.getInt("delivery_in_over"), rs.getInt("total_runs"),
                        rs.getInt("batter_runs"), rs.getBoolean("legal_delivery"), rs.getBoolean("wicket"), rs.getString("dismissal_type"),
                        rs.getInt("legal_balls"), rs.getTimestamp("created_at").toInstant()), deliveryId);
    }
}
