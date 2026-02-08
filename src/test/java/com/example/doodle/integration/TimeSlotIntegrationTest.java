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

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Integration test for time slot management endpoints.
 * Uses Testcontainers with PostgreSQL for realistic database testing.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@Import({TestSecurityConfig.class, TestRabbitMQConfig.class})
class TimeSlotIntegrationTest {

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

    private String userId;
    private String calendarId;

    @BeforeEach
    void setUp() throws Exception {
        // Create a test user
        CreateUserRequest userRequest = new CreateUserRequest("Test User " + System.nanoTime(), "test" + System.nanoTime() + "@example.com");
        MvcResult result = mockMvc.perform(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(userRequest)))
                .andExpect(status().isCreated())
                .andReturn();

        UserResponse userResponse = objectMapper.readValue(
                result.getResponse().getContentAsString(), UserResponse.class);
        userId = userResponse.id().toString();
        calendarId = userResponse.calendarId().toString();
    }

    @Test
    @DisplayName("Should create a time slot")
    void shouldCreateTimeSlot() throws Exception {
        LocalDateTime start = LocalDateTime.now().plusDays(1).withHour(9).withMinute(0).withSecond(0).withNano(0);
        LocalDateTime end = start.plusHours(1);

        CreateTimeSlotRequest request = new CreateTimeSlotRequest(start, end);

        mockMvc.perform(post("/api/v1/users/{userId}/slots", userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.calendarId").value(calendarId))
                .andExpect(jsonPath("$.busy").value(false));
    }

    @Test
    @DisplayName("Should reject overlapping time slots")
    void shouldRejectOverlappingSlots() throws Exception {
        LocalDateTime start = LocalDateTime.now().plusDays(2).withHour(10).withMinute(0).withSecond(0).withNano(0);
        LocalDateTime end = start.plusHours(1);

        CreateTimeSlotRequest request = new CreateTimeSlotRequest(start, end);

        // Create first slot
        mockMvc.perform(post("/api/v1/users/{userId}/slots", userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated());

        // Try overlapping slot
        CreateTimeSlotRequest overlapping = new CreateTimeSlotRequest(start.plusMinutes(30), end.plusMinutes(30));
        mockMvc.perform(post("/api/v1/users/{userId}/slots", userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(overlapping)))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("Should update a time slot")
    void shouldUpdateTimeSlot() throws Exception {
        // Create a slot
        LocalDateTime start = LocalDateTime.now().plusDays(3).withHour(14).withMinute(0).withSecond(0).withNano(0);
        LocalDateTime end = start.plusHours(1);
        CreateTimeSlotRequest createRequest = new CreateTimeSlotRequest(start, end);

        MvcResult createResult = mockMvc.perform(post("/api/v1/users/{userId}/slots", userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createRequest)))
                .andExpect(status().isCreated())
                .andReturn();

        TimeSlotResponse created = objectMapper.readValue(
                createResult.getResponse().getContentAsString(), TimeSlotResponse.class);

        // Update to busy
        UpdateTimeSlotRequest updateRequest = new UpdateTimeSlotRequest(null, null, true);
        mockMvc.perform(put("/api/v1/users/{userId}/slots/{slotId}", userId, created.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.busy").value(true));
    }

    @Test
    @DisplayName("Should delete a time slot")
    void shouldDeleteTimeSlot() throws Exception {
        // Create a slot
        LocalDateTime start = LocalDateTime.now().plusDays(4).withHour(9).withMinute(0).withSecond(0).withNano(0);
        LocalDateTime end = start.plusHours(1);
        CreateTimeSlotRequest createRequest = new CreateTimeSlotRequest(start, end);

        MvcResult createResult = mockMvc.perform(post("/api/v1/users/{userId}/slots", userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createRequest)))
                .andExpect(status().isCreated())
                .andReturn();

        TimeSlotResponse created = objectMapper.readValue(
                createResult.getResponse().getContentAsString(), TimeSlotResponse.class);

        // Delete
        mockMvc.perform(delete("/api/v1/users/{userId}/slots/{slotId}", userId, created.id()))
                .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("Should query slots by time range (paginated)")
    void shouldQuerySlotsByTimeRange() throws Exception {
        LocalDateTime baseTime = LocalDateTime.now().plusDays(10).withHour(9).withMinute(0).withSecond(0).withNano(0);

        // Create multiple slots
        for (int i = 0; i < 3; i++) {
            CreateTimeSlotRequest req = new CreateTimeSlotRequest(baseTime.plusHours(i * 2), baseTime.plusHours(i * 2 + 1));
            mockMvc.perform(post("/api/v1/users/{userId}/slots", userId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(req)))
                    .andExpect(status().isCreated());
        }

        // Query all in range (paginated response)
        mockMvc.perform(get("/api/v1/users/{userId}/slots", userId)
                        .param("from", baseTime.toString())
                        .param("to", baseTime.plusHours(6).toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(3)))
                .andExpect(jsonPath("$.totalElements").value(3));

        // Query only free slots
        mockMvc.perform(get("/api/v1/users/{userId}/slots", userId)
                        .param("from", baseTime.toString())
                        .param("to", baseTime.plusHours(6).toString())
                        .param("busy", "false"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(3)));
    }
}
