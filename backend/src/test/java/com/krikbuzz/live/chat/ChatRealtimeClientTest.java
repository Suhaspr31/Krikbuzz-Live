package com.krikbuzz.live.chat;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketMessage;
import org.springframework.web.socket.WebSocketSession;
import tools.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.security.Principal;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import static org.assertj.core.api.Assertions.assertThat;

class ChatRealtimeClientTest {
    private static final ObjectMapper mapper = new ObjectMapper();

    @Test void sortsMessagesArrivingDuringCatchupAndRejectsSequenceGaps() throws Exception {
        FakeSession session = new FakeSession();
        ChatRealtimeClient client = new ChatRealtimeClient("demo", session, mapper, Runnable::run, () -> { });
        client.offerLive(event(2));
        client.offerReplay(event(1));
        assertThat(client.finishReplay(1)).isTrue();
        assertThat(session.messages).containsExactly(1L, 2L);

        FakeSession gapSession = new FakeSession();
        ChatRealtimeClient gap = new ChatRealtimeClient("demo", gapSession, mapper, Runnable::run, () -> { });
        gap.beginReplay(0, 0);
        gap.finishReplay(0);
        gap.offerLive(event(2));
        assertThat(gap.isClosed()).isTrue();
        assertThat(gapSession.closedWith.getCode()).isEqualTo(1013);
    }

    @Test void slowClientIsClosedAtItsBoundedQueueAndDoesNotBlockAnotherClient() throws Exception {
        QueuedExecutor queued = new QueuedExecutor();
        FakeSession slowSocket = new FakeSession();
        FakeSession fastSocket = new FakeSession();
        ChatRealtimeClient slow = new ChatRealtimeClient("demo", slowSocket, mapper, queued, () -> { });
        ChatRealtimeClient fast = new ChatRealtimeClient("demo", fastSocket, mapper, Runnable::run, () -> { });
        slow.beginReplay(0, 0); slow.finishReplay(0);
        fast.beginReplay(0, 0); fast.finishReplay(0);
        for (long seq = 1; seq <= 65; seq++) {
            ChatMessageDto event = event(seq);
            slow.offerLive(event);
            fast.offerLive(event);
        }
        assertThat(slow.isClosed()).isTrue();
        assertThat(slowSocket.closedWith.getCode()).isEqualTo(1013);
        assertThat(fastSocket.messages).hasSize(65);
    }

    private static ChatMessageDto event(long seq) {
        return new ChatMessageDto("chat", new java.util.UUID(0, seq), "demo", seq, "Fan", "message " + seq, Instant.EPOCH);
    }

    private static final class QueuedExecutor implements Executor {
        private final ArrayDeque<Runnable> tasks = new ArrayDeque<>();
        @Override public void execute(Runnable command) { tasks.add(command); }
    }

    private static final class FakeSession implements WebSocketSession {
        private boolean open = true;
        private CloseStatus closedWith;
        private final List<Long> messages = new CopyOnWriteArrayList<>();
        public String getId() { return "chat-test"; }
        public URI getUri() { return URI.create("ws://localhost/ws/chat"); }
        public HttpHeaders getHandshakeHeaders() { return new HttpHeaders(); }
        public Map<String, Object> getAttributes() { return Map.of(); }
        public Principal getPrincipal() { return null; }
        public InetSocketAddress getLocalAddress() { return null; }
        public InetSocketAddress getRemoteAddress() { return null; }
        public String getAcceptedProtocol() { return null; }
        public void setTextMessageSizeLimit(int size) { }
        public int getTextMessageSizeLimit() { return 4096; }
        public void setBinaryMessageSizeLimit(int size) { }
        public int getBinaryMessageSizeLimit() { return 1024; }
        public List<org.springframework.web.socket.WebSocketExtension> getExtensions() { return List.of(); }
        public void sendMessage(WebSocketMessage<?> message) throws IOException {
            if (message instanceof org.springframework.web.socket.TextMessage text) {
                try { messages.add(mapper.readValue(text.getPayload(), ChatMessageDto.class).chatSeq()); }
                catch (Exception failure) { throw new IOException(failure); }
            }
        }
        public boolean isOpen() { return open; }
        public void close() { close(CloseStatus.NORMAL); }
        public void close(CloseStatus status) { closedWith = status; open = false; }
    }
}
