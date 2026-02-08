package com.example.doodle.config;

import org.springframework.amqp.core.*;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * RabbitMQ configuration for event-driven meeting notifications.
 * Defines exchanges, queues, and bindings for meeting lifecycle events.
 */
@Configuration
public class RabbitMQConfig {

    public static final String MEETING_EXCHANGE = "doodle.meeting.exchange";
    public static final String MEETING_CREATED_QUEUE = "doodle.meeting.created";
    public static final String MEETING_CANCELLED_QUEUE = "doodle.meeting.cancelled";
    public static final String MEETING_CREATED_ROUTING_KEY = "meeting.created";
    public static final String MEETING_CANCELLED_ROUTING_KEY = "meeting.cancelled";

    @Bean
    public TopicExchange meetingExchange() {
        return new TopicExchange(MEETING_EXCHANGE);
    }

    @Bean
    public Queue meetingCreatedQueue() {
        return QueueBuilder.durable(MEETING_CREATED_QUEUE).build();
    }

    @Bean
    public Queue meetingCancelledQueue() {
        return QueueBuilder.durable(MEETING_CANCELLED_QUEUE).build();
    }

    @Bean
    public Binding meetingCreatedBinding(Queue meetingCreatedQueue, TopicExchange meetingExchange) {
        return BindingBuilder.bind(meetingCreatedQueue).to(meetingExchange).with(MEETING_CREATED_ROUTING_KEY);
    }

    @Bean
    public Binding meetingCancelledBinding(Queue meetingCancelledQueue, TopicExchange meetingExchange) {
        return BindingBuilder.bind(meetingCancelledQueue).to(meetingExchange).with(MEETING_CANCELLED_ROUTING_KEY);
    }

    @Bean
    public MessageConverter jsonMessageConverter() {
        return new JacksonJsonMessageConverter();
    }
}

