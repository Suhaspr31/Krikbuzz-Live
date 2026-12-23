package com.krikbuzz.live.realtime;

import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletContextListener;
import jakarta.websocket.server.ServerContainer;
import org.springframework.stereotype.Component;

/** Applies Jakarta WebSocket defaults after the servlet container has run its initializers. */
@Component
public class WebSocketTransportListener implements ServletContextListener {
    static final int MAX_TEXT_MESSAGE_BUFFER_SIZE = 4096;
    static final int MAX_BINARY_MESSAGE_BUFFER_SIZE = 1024;
    static final long MAX_SESSION_IDLE_TIMEOUT_MILLIS = 120_000L;

    @Override
    public void contextInitialized(ServletContextEvent event) {
        ServletContext servletContext = event.getServletContext();
        Object attribute = servletContext.getAttribute(ServerContainer.class.getName());
        if (attribute == null) {
            // Mock servlet contexts do not install a Jakarta WebSocket container.
            return;
        }
        if (!(attribute instanceof ServerContainer serverContainer)) {
            throw new IllegalStateException("ServletContext WebSocket ServerContainer attribute has an unexpected type");
        }

        serverContainer.setDefaultMaxTextMessageBufferSize(MAX_TEXT_MESSAGE_BUFFER_SIZE);
        serverContainer.setDefaultMaxBinaryMessageBufferSize(MAX_BINARY_MESSAGE_BUFFER_SIZE);
        serverContainer.setDefaultMaxSessionIdleTimeout(MAX_SESSION_IDLE_TIMEOUT_MILLIS);
    }
}
