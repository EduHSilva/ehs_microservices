package com.edu.silva.notifications.configs;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;

class RabbitMQConfigTest {

    @Test
    void shouldCreateDurableEmailQueue() {
        RabbitMQConfig config = new RabbitMQConfig();
        ReflectionTestUtils.setField(config, "queueName", "email.queue");

        Queue queue = config.queue();

        assertThat(queue.getName()).isEqualTo("email.queue");
        assertThat(queue.isDurable()).isTrue();
        assertThat(queue.isExclusive()).isFalse();
        assertThat(queue.isAutoDelete()).isFalse();
    }

    @Test
    void shouldCreateJsonMessageConverter() {
        RabbitMQConfig config = new RabbitMQConfig();

        assertThat(config.messageConverter()).isInstanceOf(Jackson2JsonMessageConverter.class);
    }
}
