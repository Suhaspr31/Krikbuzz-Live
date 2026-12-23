package com.krikbuzz.live.match;

import com.krikbuzz.live.domain.CricketMatch;
import com.krikbuzz.live.domain.DeliveryRecord;
import com.krikbuzz.live.domain.MatchEventOutbox;
import com.krikbuzz.live.persistence.CricketMatchRepository;
import com.krikbuzz.live.persistence.DeliveryRecordRepository;
import com.krikbuzz.live.persistence.InningsStateRepository;
import com.krikbuzz.live.persistence.MatchEventOutboxRepository;
import com.krikbuzz.live.ai.DeliveryCommittedEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.function.Function;
import java.util.function.LongFunction;
import java.util.Map;
import java.util.function.Consumer;

/** Persistence boundary for the future scorer. It never publishes to WebSocket. */
@Service
public class DeliveryPersistenceService {
    private final CricketMatchRepository matches;
    private final DeliveryRecordRepository deliveries;
    private final InningsStateRepository innings;
    private final MatchEventOutboxRepository outbox;
    private final ApplicationEventPublisher events;
    public DeliveryPersistenceService(CricketMatchRepository matches, DeliveryRecordRepository deliveries,
                                      InningsStateRepository innings, MatchEventOutboxRepository outbox,
                                      ApplicationEventPublisher events) {
        this.matches = matches; this.deliveries = deliveries; this.innings = innings; this.outbox = outbox; this.events = events;
    }

    @Transactional
    public long persist(String matchId, String eventType, LongFunction<DeliveryRecord> deliveryFactory,
                        Function<DeliveryRecord, Map<String, Object>> payloadFactory) {
        return persist(matchId, eventType, deliveryFactory, payloadFactory, delivery -> {
            var state = innings.findById(delivery.inningsId()).orElseThrow(() -> new IllegalArgumentException("Unknown innings"));
            delivery.applyToInnings(state);
        });
    }

    @Transactional
    public long persist(String matchId, String eventType, LongFunction<DeliveryRecord> deliveryFactory,
                        Function<DeliveryRecord, Map<String, Object>> payloadFactory, Consumer<DeliveryRecord> aggregateUpdate) {
        CricketMatch lockedMatch = matches.findByIdForUpdate(matchId)
                .orElseThrow(() -> new IllegalArgumentException("Unknown match"));
        long seq = lockedMatch.allocateNextSequence();
        DeliveryRecord delivery = deliveryFactory.apply(seq);
        aggregateUpdate.accept(delivery);
        deliveries.saveAndFlush(delivery);
        outbox.saveAndFlush(new MatchEventOutbox(delivery, lockedMatch, seq, eventType, payloadFactory.apply(delivery)));
        events.publishEvent(new DeliveryCommittedEvent(delivery.getId()));
        return seq;
    }
}
