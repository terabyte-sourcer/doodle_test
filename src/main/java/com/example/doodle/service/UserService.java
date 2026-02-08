package com.example.doodle.service;

import com.example.doodle.domain.User;
import com.example.doodle.dto.CreateUserRequest;
import com.example.doodle.dto.UserResponse;
import com.example.doodle.exception.DuplicateResourceException;
import com.example.doodle.exception.ResourceNotFoundException;
import com.example.doodle.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/**
 * Service for managing users.
 * Creating a user automatically provisions a personal Calendar.
 */
@Service
public class UserService {

    private static final Logger log = LoggerFactory.getLogger(UserService.class);

    private final UserRepository userRepository;

    public UserService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    /**
     * Creates a new user with an auto-provisioned calendar.
     *
     * @param request the user creation request
     * @return the created user response
     * @throws DuplicateResourceException if email is already taken
     */
    @Transactional
    public UserResponse createUser(CreateUserRequest request) {
        if (userRepository.existsByEmail(request.email())) {
            throw new DuplicateResourceException("User with email '" + request.email() + "' already exists");
        }

        User user = new User(request.name(), request.email());
        user = userRepository.save(user);
        log.info("Created user: {} with calendar: {}", user.getId(), user.getCalendar().getId());
        return UserResponse.from(user);
    }

    /**
     * Retrieves a user by ID.
     *
     * @param userId the user ID
     * @return the user response
     * @throws ResourceNotFoundException if user not found
     */
    @Transactional(readOnly = true)
    public UserResponse getUser(UUID userId) {
        User user = findUserOrThrow(userId);
        return UserResponse.from(user);
    }

    /**
     * Lists all users.
     *
     * @return list of user responses
     */
    @Transactional(readOnly = true)
    public List<UserResponse> listUsers() {
        return userRepository.findAll().stream()
                .map(UserResponse::from)
                .toList();
    }

    /**
     * Internal helper: finds a User entity or throws ResourceNotFoundException.
     */
    User findUserOrThrow(UUID userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User", userId));
    }
}

