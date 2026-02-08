package com.example.doodle.controller;

import com.example.doodle.event.NotificationListener;
import com.example.doodle.event.NotificationListener.NotificationEntry;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * REST controller for viewing recent notification events from RabbitMQ.
 * Demonstrates that the messaging system (RabbitMQ) is working:
 * when meetings are created or cancelled, events are published to RabbitMQ,
 * consumed by {@link NotificationListener}, and made visible here.
 */
@RestController
@RequestMapping("/api/v1/notifications")
@Tag(name = "Notifications", description = "View recent RabbitMQ meeting notification events")
public class NotificationController {

    private final NotificationListener notificationListener;

    public NotificationController(NotificationListener notificationListener) {
        this.notificationListener = notificationListener;
    }

    @GetMapping
    @Operation(summary = "Get recent notifications",
               description = "Returns recent meeting notification events processed via RabbitMQ. " +
                       "Demonstrates that the messaging system is working as intended.")
    public ResponseEntity<List<NotificationEntry>> getRecentNotifications() {
        return ResponseEntity.ok(notificationListener.getRecentNotifications());
    }
}

