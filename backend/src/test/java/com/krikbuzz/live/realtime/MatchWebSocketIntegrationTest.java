package com.krikbuzz.live.realtime;

import com.krikbuzz.live.domain.DeliveryRecord;
import com.krikbuzz.live.match.DeliveryPersistenceService;
import com.krikbuzz.live.match.MatchReadService;
import com.krikbuzz.live.match.MatchScoringService;
import com.krikbuzz.live.persistence.CricketMatchRepository;
import com.krikbuzz.live.persistence.InningsStateRepository;
import com.krikbuzz.live.persistence.MatchCycleRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import jakarta.servlet.ServletContext;
import jakarta.websocket.server.ServerContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.ObjectMapper;
import java.net.URI;
import java.time.Duration;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

@Testcontainers(disabledWithoutDocker=true)
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties={"demo.simulator.enabled=false","app.realtime.dispatcher.enabled=true","app.realtime.poll-interval-ms=50"})
@DirtiesContext(classMode=DirtiesContext.ClassMode.AFTER_CLASS)
class MatchWebSocketIntegrationTest {
    @Container static final PostgreSQLContainer<?> POSTGRES=new PostgreSQLContainer<>("postgres:17").withDatabaseName("krikbuzz_ws_test").withUsername("test").withPassword("test");
    @DynamicPropertySource static void database(DynamicPropertyRegistry r){
        r.add("spring.datasource.url",POSTGRES::getJdbcUrl);r.add("spring.datasource.username",POSTGRES::getUsername);r.add("spring.datasource.password",POSTGRES::getPassword);
        r.add("security.jwt.secret-base64",com.krikbuzz.live.support.TestJwtSecret::base64);
    }
    @Value("${local.server.port}") int port;
    @Autowired ObjectMapper mapper;
    @Autowired MatchScoringService scoring;
    @Autowired MatchReadService reads;
    @Autowired DeliveryPersistenceService persistence;
    @Autowired CricketMatchRepository matches;
    @Autowired MatchCycleRepository cycles;
    @Autowired InningsStateRepository innings;
    @Autowired TransactionTemplate transactions;
    @Autowired RealtimeSessionRegistry registry;
    @Autowired OutboxDispatcher dispatcher;
    @Autowired JdbcTemplate jdbc;
    @Autowired ApplicationContext context;
    @Autowired ServletContext servletContext;

    @Test void embeddedTomcatWebSocketContainerHasConfiguredTransportLimits() {
        ServerContainer serverContainer = (ServerContainer) servletContext.getAttribute(ServerContainer.class.getName());
        assertThat(serverContainer).isNotNull();
        assertThat(serverContainer.getDefaultMaxTextMessageBufferSize()).isEqualTo(4096);
        assertThat(serverContainer.getDefaultMaxBinaryMessageBufferSize()).isEqualTo(1024);
        assertThat(serverContainer.getDefaultMaxSessionIdleTimeout()).isEqualTo(120_000L);
    }

    @Test void websocketReplayAndDispatcherBeansInitializeTogether() {
        assertThat(context.getBean(MatchWebSocketHandler.class)).isNotNull();
        assertThat(context.getBean(WebSocketReplayService.class)).isNotNull();
        assertThat(context.getBean(RealtimeSessionRegistry.class)).isSameAs(registry);
        assertThat(context.getBean(OutboxDispatcher.class)).isSameAs(dispatcher);
        assertThat(context.getBean("realtimeSendExecutor")).isInstanceOf(ThreadPoolTaskExecutor.class);
        assertThat(context.getBean("realtimeReplayExecutor")).isInstanceOf(ThreadPoolTaskExecutor.class);
        // The integration methods below connect through this same context at /ws.
        assertThat(context.getBeansOfType(MatchWebSocketHandler.class)).hasSize(1);
    }

    @Test void catchupIsExclusiveLiveFanoutReconnectsAndNeverBroadcastsRolledBackRows() throws Exception {
        long before=reads.latestSequence("demo");
        long first=scoring.simulate("demo",false).orElseThrow().seq();
        // Reconnect must replay from delivery rows even when the relay marker is already set.
        jdbc.update("update match_event_outbox set published_at=now() where match_id='demo' and seq=?",first);
        Collector one=new Collector(mapper);
        WebSocketSession sessionOne=connect(before,one);
        assertThat(one.next().seq()).isEqualTo(first); // Catch-up includes committed history after the exclusive cursor.

        Collector two=new Collector(mapper);
        WebSocketSession sessionTwo=connect(first,two);
        var second=scoring.simulate("demo",false).orElseThrow();
        assertThat(one.next().seq()).isEqualTo(second.seq());
        assertThat(two.next().seq()).isEqualTo(second.seq()); // Same live event reaches multiple spectators.
        assertThat(two.poll(Duration.ofMillis(300))).isNull(); // Exclusive cursor and no duplicate fan-out.

        sessionOne.close(CloseStatus.NORMAL);
        long third=scoring.simulate("demo",false).orElseThrow().seq();
        long fourth=scoring.simulate("demo",false).orElseThrow().seq();
        Collector reconnected=new Collector(mapper);
        WebSocketSession sessionThree=connect(second.seq(),reconnected);
        assertThat(reconnected.next().seq()).isEqualTo(third);
        assertThat(reconnected.next().seq()).isEqualTo(fourth);
        await().atMost(Duration.ofSeconds(3)).untilAsserted(()->assertThat(dispatcher.processedRows()).isGreaterThanOrEqualTo(3));
        assertThat(dispatcher.lastFailure()).isEmpty();

        long cursor=reads.latestSequence("demo");
        Collector rollbackObserver=new Collector(mapper);
        WebSocketSession sessionFour=connect(cursor,rollbackObserver);
        assertThatThrownBy(()->transactions.executeWithoutResult(status->{
            var match=matches.findByIdForUpdate("demo").orElseThrow();
            var cycle=cycles.findTopByMatchIdOrderByCycleNumberDesc("demo").orElseThrow();
            var inning=innings.findTopByCycleIdOrderByInningsNumberDesc(cycle.getId()).orElseThrow();
            persistence.persist("demo","X".repeat(41),seq->new DeliveryRecord(match,cycle,inning,seq,9999,(short)1,
                    (short)0,(short)0,(short)0,(short)0,(short)0,(short)0,(short)0,true,false,null,null),
                    event->java.util.Map.of("seq",event.sequence()));
        })).isInstanceOf(RuntimeException.class);
        assertThat(rollbackObserver.poll(Duration.ofMillis(400))).isNull();

        sessionTwo.close(CloseStatus.NORMAL);sessionThree.close(CloseStatus.NORMAL);sessionFour.close(CloseStatus.NORMAL);
        await().atMost(Duration.ofSeconds(3)).untilAsserted(()->assertThat(registry.activeSessions()).isZero());
    }

    @Test void rejectsUnknownMatchesAndInvalidCursorsDuringHandshake() {
        assertThatThrownBy(()->connect("missing",0,new Collector(mapper))).isInstanceOf(ExecutionException.class);
        assertThatThrownBy(()->connectRaw("demo","-1",new Collector(mapper))).isInstanceOf(ExecutionException.class);
        assertThatThrownBy(()->connectRaw("demo","not-a-number",new Collector(mapper))).isInstanceOf(ExecutionException.class);
        assertThatThrownBy(()->connectRaw("demo",Long.toString(reads.latestSequence("demo")+1),new Collector(mapper))).isInstanceOf(ExecutionException.class);
        assertThatThrownBy(()->connectRaw("demo","0&token=must-not-be-accepted",new Collector(mapper))).isInstanceOf(ExecutionException.class);
        WebSocketHttpHeaders disallowedOrigin=new WebSocketHttpHeaders();
        disallowedOrigin.setOrigin("https://not-allowed.example");
        assertThatThrownBy(()->new StandardWebSocketClient().execute(new Collector(mapper),disallowedOrigin,
                URI.create("ws://localhost:"+port+"/ws?matchId=demo&since=0")).get(5,TimeUnit.SECONDS)).isInstanceOf(ExecutionException.class);
    }

    private WebSocketSession connect(long since,Collector collector) throws Exception{return connectRaw("demo",Long.toString(since),collector);}
    private WebSocketSession connect(String matchId,long since,Collector collector) throws Exception{return connectRaw(matchId,Long.toString(since),collector);}
    private WebSocketSession connectRaw(String matchId,String since,Collector collector) throws Exception{
        URI uri=URI.create("ws://localhost:"+port+"/ws?matchId="+matchId+"&since="+since);
        return new StandardWebSocketClient().execute(collector,new WebSocketHttpHeaders(),uri).get(5,TimeUnit.SECONDS);
    }
    private static final class Collector extends TextWebSocketHandler {
        private final ObjectMapper mapper;
        private final BlockingQueue<BallEvent> events=new LinkedBlockingQueue<>();
        private Collector(ObjectMapper mapper){this.mapper=mapper;}
        @Override protected void handleTextMessage(WebSocketSession session,TextMessage message) throws Exception{events.add(mapper.readValue(message.getPayload(),BallEvent.class));}
        private BallEvent next() throws InterruptedException{return events.poll(5,TimeUnit.SECONDS);}
        private BallEvent poll(Duration timeout) throws InterruptedException{return events.poll(timeout.toMillis(),TimeUnit.MILLISECONDS);}
    }
}
