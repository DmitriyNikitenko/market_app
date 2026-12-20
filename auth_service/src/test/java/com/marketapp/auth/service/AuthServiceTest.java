package com.marketapp.auth.service;

import com.marketapp.auth.dto.AuthResponse;
import com.marketapp.auth.dto.LoginRequest;
import com.marketapp.auth.dto.RegisterRequest;
import com.marketapp.auth.entity.User;
import com.marketapp.auth.repository.UserRepository;
import com.marketapp.auth.security.JwtUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    private static final String OWNER_EMAIL = "owner@market.com";

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtUtil jwtUtil;

    private AuthService authService;

    @BeforeEach
    void setUp() {
        authService = new AuthService(userRepository, passwordEncoder, jwtUtil, OWNER_EMAIL);
    }

    private RegisterRequest registerRequest(String email, String password) {
        RegisterRequest req = new RegisterRequest();
        req.setEmail(email);
        req.setPassword(password);
        return req;
    }

    private LoginRequest loginRequest(String email, String password) {
        LoginRequest req = new LoginRequest();
        req.setEmail(email);
        req.setPassword(password);
        return req;
    }

    private User existingUser(Long id, String email, String hashedPassword, User.Role role) {
        User user = new User(email, hashedPassword);
        user.setId(id);
        user.setRole(role);
        return user;
    }

    @Nested
    @DisplayName("register")
    class RegisterTests {

        @Test
        void registersRegularUserWithDefaultRoleAndReturnsToken() {
            RegisterRequest req = registerRequest("user@market.com", "secret123");
            when(userRepository.existsByEmail("user@market.com")).thenReturn(false);
            when(passwordEncoder.encode("secret123")).thenReturn("$2a$10$hashed");
            when(userRepository.save(any(User.class))).thenAnswer(inv -> {
                User u = inv.getArgument(0);
                u.setId(10L);
                return u;
            });
            when(jwtUtil.generateToken(10L, "user@market.com", User.Role.USER)).thenReturn("jwt-token");

            AuthResponse response = authService.register(req);

            assertThat(response.getToken()).isEqualTo("jwt-token");

            ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
            verify(userRepository).save(captor.capture());
            assertThat(captor.getValue().getEmail()).isEqualTo("user@market.com");
            assertThat(captor.getValue().getPassword()).isEqualTo("$2a$10$hashed");
            assertThat(captor.getValue().getRole()).isEqualTo(User.Role.USER);
        }

        @Test
        void assignsOwnerRoleWhenEmailMatchesOwnerEmail() {
            RegisterRequest req = registerRequest(OWNER_EMAIL, "ownerPass123");
            when(userRepository.existsByEmail(OWNER_EMAIL)).thenReturn(false);
            when(passwordEncoder.encode("ownerPass123")).thenReturn("hashed");
            when(userRepository.save(any(User.class))).thenAnswer(inv -> {
                User u = inv.getArgument(0);
                u.setId(1L);
                return u;
            });
            when(jwtUtil.generateToken(1L, OWNER_EMAIL, User.Role.OWNER)).thenReturn("owner-jwt");

            AuthResponse response = authService.register(req);

            assertThat(response.getToken()).isEqualTo("owner-jwt");
            ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
            verify(userRepository).save(captor.capture());
            assertThat(captor.getValue().getRole()).isEqualTo(User.Role.OWNER);
        }

        @Test
        void assignsOwnerRoleWhenEmailsHaveSurroundingWhitespace() {
            AuthService serviceWithSpaces = new AuthService(
                    userRepository, passwordEncoder, jwtUtil, "  owner@market.com  "
            );
            RegisterRequest req = registerRequest(" owner@market.com ", "ownerPass123");
            when(userRepository.existsByEmail(" owner@market.com ")).thenReturn(false);
            when(passwordEncoder.encode("ownerPass123")).thenReturn("hashed");
            when(userRepository.save(any(User.class))).thenAnswer(inv -> {
                User u = inv.getArgument(0);
                u.setId(1L);
                return u;
            });
            when(jwtUtil.generateToken(1L, " owner@market.com ", User.Role.OWNER)).thenReturn("owner-jwt");

            AuthResponse response = serviceWithSpaces.register(req);

            assertThat(response.getToken()).isEqualTo("owner-jwt");
        }

        @Test
        void assignsUserRoleWhenOwnerEmailIsBlank() {
            AuthService serviceWithoutOwner = new AuthService(
                    userRepository, passwordEncoder, jwtUtil, "   "
            );
            RegisterRequest req = registerRequest("user@market.com", "secret123");
            when(userRepository.existsByEmail("user@market.com")).thenReturn(false);
            when(passwordEncoder.encode("secret123")).thenReturn("hashed");
            when(userRepository.save(any(User.class))).thenAnswer(inv -> {
                User u = inv.getArgument(0);
                u.setId(2L);
                return u;
            });
            when(jwtUtil.generateToken(2L, "user@market.com", User.Role.USER)).thenReturn("user-jwt");

            AuthResponse response = serviceWithoutOwner.register(req);

            assertThat(response.getToken()).isEqualTo("user-jwt");
            ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
            verify(userRepository).save(captor.capture());
            assertThat(captor.getValue().getRole()).isEqualTo(User.Role.USER);
        }

        @Test
        void assignsUserRoleWhenEmailDiffersInCaseFromOwnerEmail() {
            RegisterRequest req = registerRequest("OWNER@market.com", "secret123");
            when(userRepository.existsByEmail("OWNER@market.com")).thenReturn(false);
            when(passwordEncoder.encode("secret123")).thenReturn("hashed");
            when(userRepository.save(any(User.class))).thenAnswer(inv -> {
                User u = inv.getArgument(0);
                u.setId(3L);
                return u;
            });
            when(jwtUtil.generateToken(3L, "OWNER@market.com", User.Role.USER)).thenReturn("user-jwt");

            authService.register(req);

            ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
            verify(userRepository).save(captor.capture());
            assertThat(captor.getValue().getRole()).isEqualTo(User.Role.USER);
        }

        @Test
        void throwsWhenEmailAlreadyExists() {
            RegisterRequest req = registerRequest("dup@market.com", "secret123");
            when(userRepository.existsByEmail("dup@market.com")).thenReturn(true);

            assertThatThrownBy(() -> authService.register(req))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Пользователь с таким email уже существует");

            verify(passwordEncoder, never()).encode(any());
            verify(userRepository, never()).save(any());
            verifyNoInteractions(jwtUtil);
        }
    }

    @Nested
    @DisplayName("login")
    class LoginTests {

        @Test
        void logsInSuccessfullyAndReturnsTokenWithCurrentRole() {
            User user = existingUser(7L, "admin@market.com", "hashed-pw", User.Role.ADMIN);
            when(userRepository.findByEmail("admin@market.com")).thenReturn(Optional.of(user));
            when(passwordEncoder.matches("raw-pw", "hashed-pw")).thenReturn(true);
            when(jwtUtil.generateToken(7L, "admin@market.com", User.Role.ADMIN)).thenReturn("admin-jwt");

            AuthResponse response = authService.login(loginRequest("admin@market.com", "raw-pw"));

            assertThat(response.getToken()).isEqualTo("admin-jwt");
        }

        @Test
        void throwsWhenEmailNotFound() {
            when(userRepository.findByEmail("missing@market.com")).thenReturn(Optional.empty());

            assertThatThrownBy(() -> authService.login(loginRequest("missing@market.com", "raw-pw")))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Неверный email");

            verifyNoInteractions(passwordEncoder, jwtUtil);
        }

        @Test
        void throwsWhenPasswordDoesNotMatch() {
            User user = existingUser(7L, "user@market.com", "hashed-pw", User.Role.USER);
            when(userRepository.findByEmail("user@market.com")).thenReturn(Optional.of(user));
            when(passwordEncoder.matches("wrong-pw", "hashed-pw")).thenReturn(false);

            assertThatThrownBy(() -> authService.login(loginRequest("user@market.com", "wrong-pw")))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Неверный пароль");

            verifyNoInteractions(jwtUtil);
        }
    }

    @Nested
    @DisplayName("updateUserRole")
    class UpdateUserRoleTests {

        @ParameterizedTest
        @EnumSource(value = User.Role.class, names = {"USER", "STAFF", "ADMIN"})
        void updatesNonOwnerToAllowedRole(User.Role newRole) {
            User user = existingUser(5L, "staff@market.com", "hash", User.Role.USER);
            when(userRepository.findById(5L)).thenReturn(Optional.of(user));

            authService.updateUserRole(5L, newRole);

            assertThat(user.getRole()).isEqualTo(newRole);
            verify(userRepository).save(user);
        }

        @Test
        void throwsWhenNewRoleIsNull() {
            assertThatThrownBy(() -> authService.updateUserRole(5L, null))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Роль не может быть пустой");

            verifyNoInteractions(userRepository);
        }

        @Test
        void throwsAccessDeniedWhenAssigningOwnerRole() {
            assertThatThrownBy(() -> authService.updateUserRole(5L, User.Role.OWNER))
                    .isInstanceOf(AccessDeniedException.class)
                    .hasMessage("Нельзя назначить роль OWNER");

            verifyNoInteractions(userRepository);
        }

        @Test
        void throwsWhenUserNotFound() {
            when(userRepository.findById(99L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> authService.updateUserRole(99L, User.Role.STAFF))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Пользователь не найден");

            verify(userRepository, never()).save(any());
        }

        @Test
        void throwsAccessDeniedWhenModifyingExistingOwner() {
            User owner = existingUser(1L, OWNER_EMAIL, "hash", User.Role.OWNER);
            when(userRepository.findById(1L)).thenReturn(Optional.of(owner));

            assertThatThrownBy(() -> authService.updateUserRole(1L, User.Role.ADMIN))
                    .isInstanceOf(AccessDeniedException.class)
                    .hasMessage("Нельзя изменить роль OWNER");

            assertThat(owner.getRole()).isEqualTo(User.Role.OWNER);
            verify(userRepository, never()).save(any());
        }
    }

    @Nested
    @DisplayName("deleteUser")
    class DeleteUserTests {

        @ParameterizedTest
        @EnumSource(value = User.Role.class, names = {"USER", "STAFF", "ADMIN"})
        void deletesNonOwnerUser(User.Role role) {
            User user = existingUser(12L, "target@market.com", "hash", role);
            when(userRepository.findById(12L)).thenReturn(Optional.of(user));

            authService.deleteUser(12L);

            verify(userRepository).delete(user);
        }

        @Test
        void throwsWhenUserNotFound() {
            when(userRepository.findById(404L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> authService.deleteUser(404L))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Пользователь не найден");

            verify(userRepository, never()).delete(any());
        }

        @Test
        void throwsAccessDeniedWhenDeletingOwner() {
            User owner = existingUser(1L, OWNER_EMAIL, "hash", User.Role.OWNER);
            when(userRepository.findById(1L)).thenReturn(Optional.of(owner));

            assertThatThrownBy(() -> authService.deleteUser(1L))
                    .isInstanceOf(AccessDeniedException.class)
                    .hasMessage("Нельзя удалить аккаунт OWNER");

            verify(userRepository, never()).delete(any());
        }
    }
}