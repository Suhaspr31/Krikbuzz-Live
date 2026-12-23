package com.krikbuzz.live.realtime;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.web.socket.*;
import tools.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.security.Principal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.assertThat;

class RealtimeClientTest {
    private final ObjectMapper mapper=new ObjectMapper();

    @Test void slowClientHasBoundedQueueAndClosesWithRecoverableStatus() throws Exception {
        var sender=Executors.newSingleThreadExecutor();
        var session=new FakeSession(true);
        var client=new RealtimeClient("demo",0,session,mapper,sender,()->{});
        try {
            client.finishReplay(0);
            client.offerLive(event(1));
            assertThat(session.sendStarted.await(2,TimeUnit.SECONDS)).isTrue();
            for(long seq=2;seq<=514&&!client.isClosed();seq++)client.offerLive(event(seq));
            assertThat(client.isClosed()).isTrue();
            assertThat(session.closedWith.getCode()).isEqualTo(1013);
        } finally {
            session.releaseSend.countDown();sender.shutdownNow();sender.awaitTermination(2,TimeUnit.SECONDS);
        }
    }

    @Test void replayAndLiveMergeDeduplicatesAndClosesRatherThanSkippingAGap() throws Exception {
        var session=new FakeSession(false);
        var client=new RealtimeClient("demo",0,session,mapper,Runnable::run,()->{});
        assertThat(client.offerReplay(event(1))).isTrue();
        client.finishReplay(1);
        client.offerLive(event(1));
        client.offerLive(event(3)); // Seq 2 is missing; do not silently skip it.
        assertThat(client.isClosed()).isTrue();
        assertThat(session.closedWith.getCode()).isEqualTo(1013);
    }

    @Test void eventCommittedDuringReplayIsMergedAfterTheReplayBoundary() throws Exception {
        var session=new FakeSession(false);
        var client=new RealtimeClient("demo",0,session,mapper,Runnable::run,()->{});
        client.offerLive(event(2)); // Dispatcher observes a live event while replay is still active.
        client.offerReplay(event(1));
        client.finishReplay(1);
        assertThat(session.messages).hasSize(2);
        assertThat(session.messages.stream().map(text->mapper.readValue(text,BallEvent.class).seq()).toList()).containsExactly(1L,2L);
    }

    private BallEvent event(long seq){return new BallEvent("ball","demo",seq,1,1,0,(int)seq,(short)0,(short)0,(short)0,(short)0,(short)0,(short)0,true,false,null,(int)seq,(short)0,(int)seq,Instant.EPOCH);}
    private static final class FakeSession implements WebSocketSession {
        private final boolean block;
        private final CountDownLatch sendStarted=new CountDownLatch(1),releaseSend=new CountDownLatch(1);
        private volatile boolean open=true;
        private volatile CloseStatus closedWith;
        private final List<String> messages=new CopyOnWriteArrayList<>();
        private FakeSession(boolean block){this.block=block;}
        public String getId(){return "fake";} public URI getUri(){return URI.create("ws://localhost/ws");}
        public HttpHeaders getHandshakeHeaders(){return new HttpHeaders();} public Map<String,Object> getAttributes(){return Map.of();}
        public Principal getPrincipal(){return null;} public InetSocketAddress getLocalAddress(){return null;} public InetSocketAddress getRemoteAddress(){return null;}
        public String getAcceptedProtocol(){return null;} public void setTextMessageSizeLimit(int size){} public int getTextMessageSizeLimit(){return 1024;}
        public void setBinaryMessageSizeLimit(int size){} public int getBinaryMessageSizeLimit(){return 1024;} public List<WebSocketExtension> getExtensions(){return List.of();}
        public void sendMessage(WebSocketMessage<?> message)throws IOException{sendStarted.countDown();if(message instanceof TextMessage text)messages.add(text.getPayload());if(block)try{releaseSend.await();}catch(InterruptedException e){Thread.currentThread().interrupt();throw new IOException(e);}}
        public boolean isOpen(){return open;} public void close(){close(CloseStatus.NORMAL);} public void close(CloseStatus status){closedWith=status;open=false;releaseSend.countDown();}
    }
}
