package com.krikbuzz.live;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import com.krikbuzz.live.match.DemoSimulator;
import com.krikbuzz.live.chat.ChatModerationService;
import com.krikbuzz.live.chat.ChatService;
import com.krikbuzz.live.realtime.MatchWebSocketHandler;
import com.krikbuzz.live.realtime.OutboxDispatcher;
import com.krikbuzz.live.realtime.ChatWebSocketHandler;
import com.krikbuzz.live.realtime.RealtimeSessionRegistry;
import com.krikbuzz.live.realtime.WebSocketTransportListener;
import com.krikbuzz.live.realtime.WebSocketReplayService;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletContextEvent;
import jakarta.websocket.server.ServerContainer;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = {"app.ai.provider=none", "spring.ai.model.chat=none", "spring.ai.google.genai.api-key="})
class KrikbuzzApplicationTest {
    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17")
            .withDatabaseName("krikbuzz_context_test").withUsername("test").withPassword("test");

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("security.jwt.secret-base64", com.krikbuzz.live.support.TestJwtSecret::base64);
    }

    @Autowired ApplicationContext context;
    @Autowired ServletContext servletContext;
    @Autowired WebSocketTransportListener webSocketTransportListener;
    @Autowired ChatModerationService chatModerationService;
    @Autowired ChatService chatService;
    @Autowired ObjectProvider<com.krikbuzz.live.ai.AiProvider> aiProviders;

    @Test
    void contextLoads() { }

    @Test
    void noKeyAiConfigurationStartsWithoutCreatingProvider() {
        assertThat(aiProviders.getIfAvailable()).isNull();
    }

    @Test
    void mockServletContextWiresChatServices() {
        assertThat(context.getBean(ChatModerationService.class)).isSameAs(chatModerationService);
        assertThat(context.getBean(ChatService.class)).isSameAs(chatService);
    }

    @Test
    void ordinaryIntegrationContextDoesNotStartDemoScheduler() {
        assertThat(context.getBeansOfType(DemoSimulator.class)).isEmpty();
        assertThat(context.getBeansOfType(OutboxDispatcher.class)).isEmpty();
    }

    @Test
    void ordinaryIntegrationContextWiresWebSocketWithoutStartingOutboxDispatcher() {
        assertThat(context.getBeansOfType(MatchWebSocketHandler.class)).hasSize(1);
        assertThat(context.getBeansOfType(WebSocketReplayService.class)).hasSize(1);
        assertThat(context.getBeansOfType(RealtimeSessionRegistry.class)).hasSize(1);
        assertThat(context.getBean("realtimeSendExecutor")).isInstanceOf(ThreadPoolTaskExecutor.class);
        assertThat(context.getBean("realtimeReplayExecutor")).isInstanceOf(ThreadPoolTaskExecutor.class);
        assertThat(context.getBeansOfType(OutboxDispatcher.class)).isEmpty();
        assertThat(context.getBean(ChatWebSocketHandler.class)).isNotNull();
    }

    @Test
    void mockServletContextWithoutServerContainerStartsAndSkipsTransportConfiguration() {
        assertThat(servletContext.getAttribute(ServerContainer.class.getName())).isNull();
        webSocketTransportListener.contextInitialized(new ServletContextEvent(servletContext));
    }
}
