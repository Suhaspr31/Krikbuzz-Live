package com.krikbuzz.live.ai;

import org.junit.jupiter.api.Test;
import org.springframework.ai.model.google.genai.autoconfigure.chat.GoogleGenAiChatAutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class SpringAiConfigurationTest {
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(GoogleGenAiChatAutoConfiguration.class));

    @Test
    void noKeySelectionDisablesGoogleGenAiAutoConfiguration() {
        runner.withPropertyValues(
                        "app.ai.provider=none",
                        "spring.ai.model.chat=none",
                        "spring.ai.google.genai.api-key=")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean("googleGenAiClient");
                });
    }

    @Test
    void enablingGoogleGenAiWithoutCredentialsFailsDuringConfiguration() {
        runner.withPropertyValues(
                        "app.ai.provider=google-genai",
                        "spring.ai.model.chat=google-genai",
                        "spring.ai.google.genai.api-key=",
                        "spring.ai.google.genai.project-id=",
                        "spring.ai.google.genai.location=")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure())
                            .hasRootCauseMessage("Incomplete Google GenAI configuration: Provide 'api-key' for Gemini API or 'project-id' and 'location' for Vertex AI.");
                });
    }
}
