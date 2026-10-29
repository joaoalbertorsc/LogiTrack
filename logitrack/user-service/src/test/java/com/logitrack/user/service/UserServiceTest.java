package com.logitrack.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.Set;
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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @InjectMocks
    private UserService userService;

    private static User userWithId(UUID id, String email, Role role) {
        User user = new User("Test User", email, "hashed-password", role);
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }

    private static AuthenticatedUser caller(UUID id, Role role) {
        return new AuthenticatedUser(id, "Caller", "caller@logitrack.com", Set.of(role));
    }

    @Test
    void registerCreatesAClienteWithAnEncodedPasswordAndNormalizedEmail() {
        when(userRepository.existsByEmail("ana@logitrack.com")).thenReturn(false);
        when(passwordEncoder.encode("secret123")).thenReturn("encoded");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        UserResponse response = userService.register(
                new RegisterUserRequest("  Ana Souza ", "  Ana@LogiTrack.com ", "secret123"));

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        User saved = captor.getValue();
        assertThat(saved.getEmail()).isEqualTo("ana@logitrack.com");
        assertThat(saved.getName()).isEqualTo("Ana Souza");
        assertThat(saved.getPasswordHash()).isEqualTo("encoded");
        assertThat(saved.getRole()).isEqualTo(Role.CLIENTE);
        assertThat(saved.isActive()).isTrue();
        assertThat(response.role()).isEqualTo(Role.CLIENTE);
    }

    @Test
    void registerRejectsAnEmailThatIsAlreadyInUse() {
        when(userRepository.existsByEmail("ana@logitrack.com")).thenReturn(true);

        assertThatThrownBy(() -> userService.register(new RegisterUserRequest("Ana", "ana@logitrack.com", "secret123")))
                .isInstanceOf(ConflictException.class);

        verify(userRepository, never()).save(any());
    }

    @Test
    void createHonoursTheRequestedRole() {
        when(userRepository.existsByEmail("rui@logitrack.com")).thenReturn(false);
        when(passwordEncoder.encode("secret123")).thenReturn("encoded");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        UserResponse response = userService.create(
                new CreateUserRequest("Rui", "rui@logitrack.com", "secret123", Role.ENTREGADOR));

        assertThat(response.role()).isEqualTo(Role.ENTREGADOR);
    }

    @Test
    void findAllMapsEntitiesToResponses() {
        User user = userWithId(UUID.randomUUID(), "ana@logitrack.com", Role.CLIENTE);
        when(userRepository.findAll(PageRequest.of(0, 10))).thenReturn(new PageImpl<>(List.of(user)));

        Page<UserResponse> page = userService.findAll(PageRequest.of(0, 10));

        assertThat(page.getContent()).extracting(UserResponse::email).containsExactly("ana@logitrack.com");
    }

    @Test
    void anUserCanViewItsOwnAccount() {
        UUID id = UUID.randomUUID();
        when(userRepository.findById(id)).thenReturn(Optional.of(userWithId(id, "ana@logitrack.com", Role.CLIENTE)));

        UserResponse response = userService.findById(id, caller(id, Role.CLIENTE));

        assertThat(response.id()).isEqualTo(id);
    }

    @Test
    void anAdminCanViewAnyAccount() {
        UUID id = UUID.randomUUID();
        when(userRepository.findById(id)).thenReturn(Optional.of(userWithId(id, "ana@logitrack.com", Role.CLIENTE)));

        assertThat(userService.findById(id, caller(UUID.randomUUID(), Role.ADMIN)).id()).isEqualTo(id);
    }

    @Test
    void aNonAdminCannotViewSomeoneElsesAccount() {
        assertThatThrownBy(() -> userService.findById(UUID.randomUUID(), caller(UUID.randomUUID(), Role.CLIENTE)))
                .isInstanceOf(ForbiddenOperationException.class);

        verify(userRepository, never()).findById(any());
    }

    @Test
    void findByIdFailsWhenTheUserDoesNotExist() {
        UUID id = UUID.randomUUID();
        when(userRepository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.findById(id, caller(UUID.randomUUID(), Role.ADMIN)))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void changeRoleUpdatesTheUser() {
        UUID id = UUID.randomUUID();
        User user = userWithId(id, "rui@logitrack.com", Role.CLIENTE);
        when(userRepository.findById(id)).thenReturn(Optional.of(user));
        when(userRepository.save(user)).thenReturn(user);

        UserResponse response = userService.changeRole(id, Role.ENTREGADOR, caller(UUID.randomUUID(), Role.ADMIN));

        assertThat(response.role()).isEqualTo(Role.ENTREGADOR);
    }

    @Test
    void anAdminCannotChangeItsOwnRole() {
        UUID adminId = UUID.randomUUID();

        assertThatThrownBy(() -> userService.changeRole(adminId, Role.CLIENTE, caller(adminId, Role.ADMIN)))
                .isInstanceOf(ConflictException.class);

        verify(userRepository, never()).save(any());
    }

    @Test
    void deactivateMarksTheUserAsInactive() {
        UUID id = UUID.randomUUID();
        User user = userWithId(id, "rui@logitrack.com", Role.ENTREGADOR);
        when(userRepository.findById(id)).thenReturn(Optional.of(user));

        userService.deactivate(id, caller(UUID.randomUUID(), Role.ADMIN));

        assertThat(user.isActive()).isFalse();
        verify(userRepository).save(user);
    }

    @Test
    void anAdminCannotDeactivateItself() {
        UUID adminId = UUID.randomUUID();

        assertThatThrownBy(() -> userService.deactivate(adminId, caller(adminId, Role.ADMIN)))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void authenticateReturnsTheUserForValidCredentials() {
        User user = userWithId(UUID.randomUUID(), "ana@logitrack.com", Role.CLIENTE);
        when(userRepository.findByEmail("ana@logitrack.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("secret123", "hashed-password")).thenReturn(true);

        UserResponse response = userService.authenticate(" Ana@LogiTrack.com", "secret123");

        assertThat(response.email()).isEqualTo("ana@logitrack.com");
    }

    @Test
    void authenticateRejectsAWrongPassword() {
        User user = userWithId(UUID.randomUUID(), "ana@logitrack.com", Role.CLIENTE);
        when(userRepository.findByEmail("ana@logitrack.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("wrong", "hashed-password")).thenReturn(false);

        assertThatThrownBy(() -> userService.authenticate("ana@logitrack.com", "wrong"))
                .isInstanceOf(InvalidCredentialsException.class);
    }

    @Test
    void authenticateRejectsUnknownEmails() {
        when(userRepository.findByEmail("ghost@logitrack.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.authenticate("ghost@logitrack.com", "secret123"))
                .isInstanceOf(InvalidCredentialsException.class);
    }

    @Test
    void authenticateRejectsInactiveUsersWithoutCheckingThePassword() {
        User user = userWithId(UUID.randomUUID(), "ana@logitrack.com", Role.CLIENTE);
        user.deactivate();
        when(userRepository.findByEmail("ana@logitrack.com")).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> userService.authenticate("ana@logitrack.com", "secret123"))
                .isInstanceOf(InvalidCredentialsException.class);

        verify(passwordEncoder, never()).matches(any(), any());
    }

    @Test
    void findActiveByIdHidesInactiveUsers() {
        UUID id = UUID.randomUUID();
        User user = userWithId(id, "ana@logitrack.com", Role.CLIENTE);
        user.deactivate();
        when(userRepository.findById(id)).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> userService.findActiveById(id)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void ensureAdminExistsCreatesTheAdminWhenNoneExists() {
        when(userRepository.existsByRole(Role.ADMIN)).thenReturn(false);
        when(userRepository.existsByEmail("admin@logitrack.com")).thenReturn(false);
        when(passwordEncoder.encode("Admin@123")).thenReturn("encoded");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        boolean created = userService.ensureAdminExists("Admin", "admin@logitrack.com", "Admin@123");

        assertThat(created).isTrue();
        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        assertThat(captor.getValue().getRole()).isEqualTo(Role.ADMIN);
    }

    @Test
    void ensureAdminExistsDoesNothingWhenAnAdminAlreadyExists() {
        when(userRepository.existsByRole(Role.ADMIN)).thenReturn(true);

        assertThat(userService.ensureAdminExists("Admin", "admin@logitrack.com", "Admin@123")).isFalse();

        verify(userRepository, never()).save(any());
    }
}
