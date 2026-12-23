package com.krikbuzz.live.ai;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.template.NoOpTemplateRenderer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Optional Gemini adapter implemented through Spring AI's portable ChatClient. */
@Component
@ConditionalOnProperty(prefix = "app.ai", name = "provider", havingValue = "google-genai")
public class SpringAiGoogleProvider implements AiProvider {
    private final ChatClient client;

    public SpringAiGoogleProvider(ChatClient.Builder builder) {
        this.client = builder.defaultTemplateRenderer(new NoOpTemplateRenderer()).build();
    }

    @Override
    public String generate(String systemInstruction, String factualContext) {
        return client.prompt().system(systemInstruction).user(factualContext).call().content();
    }
}
