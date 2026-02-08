package com.example.doodle.integration;

import com.example.doodle.config.TestRabbitMQConfig;
import com.example.doodle.config.TestSecurityConfig;
import com.example.doodle.dto.*;
import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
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

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Integration test for meeting scheduling endpoints.
 * Tests the full booking lifecycle: create slot → book meeting → query → cancel.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@Import({TestSecurityConfig.class, TestRabbitMQConfig.class})
class MeetingIntegrationTest {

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

    private UUID organizerId;
    private UUID participantId;

    @BeforeEach
    void setUp() throws Exception {
        // Create organizer
        organizerId = createUser("Organizer " + System.nanoTime(), "org" + System.nanoTime() + "@test.com");
        // Create participant
        participantId = createUser("Participant " + System.nanoTime(), "part" + System.nanoTime() + "@test.com");
    }

    @Test
    @DisplayName("Full meeting lifecycle: create slot → book meeting → query → cancel")
    void fullMeetingLifecycle() throws Exception {
        LocalDateTime start = LocalDateTime.now().plusDays(5).withHour(10).withMinute(0).withSecond(0).withNano(0);
        LocalDateTime end = start.plusHours(1);

        // 1. Create a time slot for organizer
        UUID slotId = createTimeSlot(organizerId, start, end);

        // 2. Book a meeting
        CreateMeetingRequest meetingRequest = new CreateMeetingRequest(
                slotId, organizerId, "Sprint Planning", "Bi-weekly sprint planning", Set.of(participantId));

        MvcResult meetingResult = mockMvc.perform(post("/api/v1/meetings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(meetingRequest)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("Sprint Planning"))
                .andExpect(jsonPath("$.timeSlot.busy").value(true))
                .andExpect(jsonPath("$.organizer.id").value(organizerId.toString()))
                .andExpect(jsonPath("$.participants", hasSize(1)))
                .andReturn();

        MeetingResponse meeting = objectMapper.readValue(
                meetingResult.getResponse().getContentAsString(), MeetingResponse.class);

        // 3. Verify the slot is now busy (paginated response)
        mockMvc.perform(get("/api/v1/users/{userId}/slots", organizerId)
                        .param("from", start.minusHours(1).toString())
                        .param("to", end.plusHours(1).toString())
                        .param("busy", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)));

        // 4. Get the meeting details
        mockMvc.perform(get("/api/v1/meetings/{meetingId}", meeting.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Sprint Planning"));

        // 5. Query user meetings (paginated response)
        mockMvc.perform(get("/api/v1/users/{userId}/meetings", organizerId)
                        .param("from", start.minusHours(1).toString())
                        .param("to", end.plusHours(1).toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)));

        // 6. Cancel the meeting
        mockMvc.perform(delete("/api/v1/meetings/{meetingId}", meeting.id()))
                .andExpect(status().isNoContent());

        // 7. Verify slot is free again (paginated response)
        mockMvc.perform(get("/api/v1/users/{userId}/slots", organizerId)
                        .param("from", start.minusHours(1).toString())
                        .param("to", end.plusHours(1).toString())
                        .param("busy", "false"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)));
    }

    @Test
    @DisplayName("Should prevent double-booking a slot")
    void shouldPreventDoubleBooking() throws Exception {
        LocalDateTime start = LocalDateTime.now().plusDays(6).withHour(14).withMinute(0).withSecond(0).withNano(0);
        LocalDateTime end = start.plusHours(1);

        UUID slotId = createTimeSlot(organizerId, start, end);

        // First booking should succeed
        CreateMeetingRequest firstRequest = new CreateMeetingRequest(
                slotId, organizerId, "Meeting 1", null, Set.of(participantId));

        mockMvc.perform(post("/api/v1/meetings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(firstRequest)))
                .andExpect(status().isCreated());

        // Second booking on same slot should fail
        CreateMeetingRequest secondRequest = new CreateMeetingRequest(
                slotId, organizerId, "Meeting 2", null, Set.of(participantId));

        mockMvc.perform(post("/api/v1/meetings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(secondRequest)))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("Should query aggregated availability")
    void shouldQueryAggregatedAvailability() throws Exception {
        LocalDateTime baseTime = LocalDateTime.now().plusDays(7).withHour(9).withMinute(0).withSecond(0).withNano(0);

        // Create slots for both users
        createTimeSlot(organizerId, baseTime, baseTime.plusHours(1));
        createTimeSlot(organizerId, baseTime.plusHours(2), baseTime.plusHours(3));
        createTimeSlot(participantId, baseTime.plusHours(1), baseTime.plusHours(2));

        // Query availability
        mockMvc.perform(get("/api/v1/availability")
                        .param("userIds", organizerId.toString(), participantId.toString())
                        .param("from", baseTime.toString())
                        .param("to", baseTime.plusHours(4).toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.users", hasSize(2)))
                .andExpect(jsonPath("$.users[*].freeSlots").isNotEmpty());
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
