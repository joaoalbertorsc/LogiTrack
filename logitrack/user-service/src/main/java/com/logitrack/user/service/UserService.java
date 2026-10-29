package com.logitrack.user.service;

import java.util.Locale;
import java.util.UUID;

import com.logitrack.user.dto.CreateUserRequest;
import com.logitrack.user.dto.RegisterUserRequest;
import com.logitrack.user.dto.UserResponse;
import com.logitrack.user.entity.Role;
import com.logitrack.user.entity.User;
import com.logitrack.user.exception.ConflictException;
import com.logitrack.user.exception.ForbiddenOperationException;
import com.logitrack.user.exception.InvalidCredentialsException;
import com.logitrack.user.exception.ResourceNotFoundException;
import com.logitrack.user.repository.UserRepository;
import com.logitrack.user.security.AuthenticatedUser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {

    private static final Logger log = LoggerFactory.getLogger(UserService.class);

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public UserService(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    /**
     * Public self-registration: always creates a CLIENTE.
     */
    @Transactional
    public UserResponse register(RegisterUserRequest request) {
        return createUser(request.name(), request.email(), request.password(), Role.CLIENTE);
    }

    /**
     * Admin-driven creation, the only way to create ADMIN and ENTREGADOR accounts.
     */
    @Transactional
    public UserResponse create(CreateUserRequest request) {
        return createUser(request.name(), request.email(), request.password(), request.role());
    }

    @Transactional(readOnly = true)
    public Page<UserResponse> findAll(Pageable pageable) {
        return userRepository.findAll(pageable).map(UserResponse::from);
    }

    @Transactional(readOnly = true)
    public UserResponse findById(UUID id, AuthenticatedUser caller) {
        if (!caller.isAdmin() && !caller.id().equals(id)) {
            throw new ForbiddenOperationException("You can only view your own account");
        }
        return UserResponse.from(getUser(id));
    }

    @Transactional
    public UserResponse changeRole(UUID id, Role newRole, AuthenticatedUser caller) {
        if (caller.id().equals(id)) {
            throw new ConflictException("Administrators cannot change their own role");
        }
        User user = getUser(id);
        user.changeRole(newRole);
        log.info("Role of user {} changed to {} by {}", id, newRole, caller.id());
        return UserResponse.from(userRepository.save(user));
    }

    @Transactional
    public void deactivate(UUID id, AuthenticatedUser caller) {
        if (caller.id().equals(id)) {
            throw new ConflictException("Administrators cannot deactivate their own account");
        }
        User user = getUser(id);
        user.deactivate();
        userRepository.save(user);
        log.info("User {} deactivated by {}", id, caller.id());
    }

    /**
     * Verifies credentials for the auth-service. Unknown users, inactive users and wrong passwords
     * are deliberately indistinguishable.
     */
    @Transactional(readOnly = true)
    public UserResponse authenticate(String email, String password) {
        return userRepository.findByEmail(normalizeEmail(email))
                .filter(User::isActive)
                .filter(user -> passwordEncoder.matches(password, user.getPasswordHash()))
                .map(UserResponse::from)
                .orElseThrow(InvalidCredentialsException::new);
    }

    @Transactional(readOnly = true)
    public UserResponse findActiveById(UUID id) {
        return userRepository.findById(id)
                .filter(User::isActive)
                .map(UserResponse::from)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + id));
    }

    /**
     * Creates the initial administrator when the system has none.
     *
     * @return true when an administrator was created
     */
    @Transactional
    public boolean ensureAdminExists(String name, String email, String password) {
        if (userRepository.existsByRole(Role.ADMIN)) {
            return false;
        }
        createUser(name, email, password, Role.ADMIN);
        return true;
    }

    private UserResponse createUser(String name, String email, String rawPassword, Role role) {
        String normalizedEmail = normalizeEmail(email);
        if (userRepository.existsByEmail(normalizedEmail)) {
            throw new ConflictException("Email is already registered");
        }
        User user = new User(name.trim(), normalizedEmail, passwordEncoder.encode(rawPassword), role);
        return UserResponse.from(userRepository.save(user));
    }

    private User getUser(UUID id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + id));
    }

    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
