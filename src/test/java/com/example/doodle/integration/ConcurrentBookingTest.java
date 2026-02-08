package com.example.doodle.integration;

import com.example.doodle.config.TestRabbitMQConfig;
import com.example.doodle.config.TestSecurityConfig;
import com.example.doodle.dto.*;
import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.LocalDateTime;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Concurrent booking test to verify that optimistic locking prevents double-booking.
 * Simulates multiple threads trying to book the same time slot simultaneously.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@Import({TestSecurityConfig.class, TestRabbitMQConfig.class})
class ConcurrentBookingTest {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine")
            .withDatabaseName("doodle_test")
            .withUsername("test")
            .withPassword("test");

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    @DisplayName("Only one of multiple concurrent booking attempts should succeed")
    void onlyOneBookingShouldSucceedConcurrently() throws Exception {
        // Setup: create organizer and participants
        UUID organizerId = createUser("Concurrent Org " + System.nanoTime(), "concorg" + System.nanoTime() + "@test.com");

        int threadCount = 10;
        UUID[] participantIds = new UUID[threadCount];
        for (int i = 0; i < threadCount; i++) {
            participantIds[i] = createUser(
                    "Participant " + i + " " + System.nanoTime(),
                    "concpart" + i + System.nanoTime() + "@test.com");
        }

        // Create a single time slot
        LocalDateTime start = LocalDateTime.now().plusDays(20).withHour(10).withMinute(0).withSecond(0).withNano(0);
        LocalDateTime end = start.plusHours(1);
        UUID slotId = createTimeSlot(organizerId, start, end);

        // Concurrent booking attempts
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger failureCount = new AtomicInteger(0);

        for (int i = 0; i < threadCount; i++) {
            final int idx = i;
            executor.submit(() -> {
                try {
                    startLatch.await(); // All threads start at the same time

                    CreateMeetingRequest request = new CreateMeetingRequest(
                            slotId, organizerId,
                            "Meeting " + idx,
                            "Concurrent test",
                            Set.of(participantIds[idx]));

                    MvcResult result = mockMvc.perform(post("/api/v1/meetings")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(objectMapper.writeValueAsString(request)))
                            .andReturn();

                    int statusCode = result.getResponse().getStatus();
                    if (statusCode == 201) {
                        successCount.incrementAndGet();
                    } else {
                        failureCount.incrementAndGet();
                    }
                } catch (Exception e) {
                    failureCount.incrementAndGet();
                }
            });
        }

        // Release all threads
        startLatch.countDown();
        executor.shutdown();
        boolean finished = executor.awaitTermination(30, TimeUnit.SECONDS);
        assertThat(finished).isTrue();

        // Verify: exactly one booking should succeed
        assertThat(successCount.get())
                .as("Exactly one concurrent booking should succeed")
                .isEqualTo(1);

        assertThat(failureCount.get())
                .as("All other concurrent bookings should fail")
                .isEqualTo(threadCount - 1);
    }

    // === Helper methods ===

    private UUID createUser(String name, String email) throws Exception {
        CreateUserRequest request = new CreateUserRequest(name, email);
        MvcResult result = mockMvc.perform(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andReturn();

        UserResponse response = objectMapper.readValue(
                result.getResponse().getContentAsString(), UserResponse.class);
        return response.id();
    }

    private UUID createTimeSlot(UUID userId, LocalDateTime start, LocalDateTime end) throws Exception {
        CreateTimeSlotRequest request = new CreateTimeSlotRequest(start, end);
        MvcResult result = mockMvc.perform(post("/api/v1/users/{userId}/slots", userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andReturn();

        TimeSlotResponse response = objectMapper.readValue(
                result.getResponse().getContentAsString(), TimeSlotResponse.class);
        return response.id();
    }
}
