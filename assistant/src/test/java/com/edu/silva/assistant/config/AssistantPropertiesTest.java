package com.edu.silva.assistant.config;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AssistantPropertiesTest {

    @Test
    void shouldExposeNestedConfigurationValues() {
        AssistantProperties.Groq groq = new AssistantProperties.Groq(
                "gsk-key", "http://groq.local", "model-a", "model-b", 1024);
        AssistantProperties.Quota quota = new AssistantProperties.Quota(10, 50);

        AssistantProperties properties = new AssistantProperties(groq, "http://finances.local", "secret", quota);

        assertThat(properties.groq()).isSameAs(groq);
        assertThat(properties.groq().apiKey()).isEqualTo("gsk-key");
        assertThat(properties.groq().baseUrl()).isEqualTo("http://groq.local");
        assertThat(properties.groq().model()).isEqualTo("model-a");
        assertThat(properties.groq().fallbackModel()).isEqualTo("model-b");
        assertThat(properties.groq().maxOutputTokens()).isEqualTo(1024);
        assertThat(properties.financesUrl()).isEqualTo("http://finances.local");
        assertThat(properties.internalToken()).isEqualTo("secret");
        assertThat(properties.quota()).isSameAs(quota);
        assertThat(properties.quota().perUserDaily()).isEqualTo(10);
        assertThat(properties.quota().globalDaily()).isEqualTo(50);
    }

    @Test
    void shouldAllowNullNestedValues() {
        AssistantProperties properties = new AssistantProperties(null, null, null, null);

        assertThat(properties.groq()).isNull();
        assertThat(properties.financesUrl()).isNull();
        assertThat(properties.internalToken()).isNull();
        assertThat(properties.quota()).isNull();
    }
}
