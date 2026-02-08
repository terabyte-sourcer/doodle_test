package com.example.doodle.config;

import com.example.doodle.event.MeetingEventPublisher;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import static org.mockito.Mockito.mock;

/**
 * Test configuration that provides a mock RabbitTemplate and MeetingEventPublisher.
 * Prevents tests from needing a real RabbitMQ broker.
 */
@TestConfiguration
public class TestRabbitMQConfig {

    @Bean
    @Primary
    public RabbitTemplate mockRabbitTemplate() {
        return mock(RabbitTemplate.class);
    }

    @Bean
    @Primary
    public MeetingEventPublisher mockMeetingEventPublisher() {
        return mock(MeetingEventPublisher.class);
    }
}

