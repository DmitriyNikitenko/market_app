package com.marketapp.auth.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.marketapp.auth.dto.AuthResponse;
import com.marketapp.auth.dto.LoginRequest;
import com.marketapp.auth.dto.RegisterRequest;
import com.marketapp.auth.dto.UpdateRoleRequest;
import com.marketapp.auth.entity.User;
import com.marketapp.auth.security.SecurityConfig;
import com.marketapp.auth.service.AuthService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(AuthController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = "internal.secret=test-internal-secret")
class AuthControllerTest {

    private static final String INTERNAL_SECRET = "test-internal-secret";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private AuthService authService;

    @Nested
    @DisplayName("POST /api/auth/register")
    class RegisterEndpointTests {

        @Test
        void returns201WithTokenWhenValid() throws Exception {
            RegisterRequest req = new RegisterRequest();
            req.setEmail("user@example.com");
            req.setPassword("password123");
            when(authService.register(any(RegisterRequest.class))).thenReturn(new AuthResponse("jwt-123"));

            mockMvc.perform(post("/api/auth/register")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(req)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.token").value("jwt-123"));
        }

        @Test
        void returns400WhenEmailFormatInvalid() throws Exception {
            RegisterRequest req = new RegisterRequest();
            req.setEmail("bad-email");
            req.setPassword("password123");

            mockMvc.perform(post("/api/auth/register")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(req)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.details", containsString("Неверный формат адреса электронной почты")));

            verifyNoInteractions(authService);
        }

        @Test
        void returns400WhenEmailBlank() throws Exception {
            RegisterRequest req = new RegisterRequest();
            req.setEmail("");
            req.setPassword("password123");

            mockMvc.perform(post("/api/auth/register")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(req)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.details", containsString("Адрес электронной почты не может быть пустым.")));

            verifyNoInteractions(authService);
        }

        @Test
        void returns400WhenPasswordTooShort() throws Exception {
            RegisterRequest req = new RegisterRequest();
            req.setEmail("user@example.com");
            req.setPassword("12345");

            mockMvc.perform(post("/api/auth/register")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(req)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.details", containsString("Пароль должен содержать не менее 6 символов.")));

            verifyNoInteractions(authService);
        }

        @Test
        void returns400WhenDuplicateEmail() throws Exception {
            RegisterRequest req = new RegisterRequest();
            req.setEmail("user@example.com");
            req.setPassword("password123");
            when(authService.register(any(RegisterRequest.class)))
                    .thenThrow(new IllegalArgumentException("Пользователь с таким email уже существует"));

            mockMvc.perform(post("/api/auth/register")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(req)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.details").value("Пользователь с таким email уже существует"));
        }

        @Test
        void returns400WhenMalformedJson() throws Exception {
            mockMvc.perform(post("/api/auth/register")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{broken-json"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.details").value("Некорректное тело запроса"));

            verifyNoInteractions(authService);
        }

        @Test
        void returns500OnUnexpectedException() throws Exception {
            RegisterRequest req = new RegisterRequest();
            req.setEmail("user@example.com");
            req.setPassword("password123");
            when(authService.register(any(RegisterRequest.class)))
                    .thenThrow(new RuntimeException("DB connection lost"));

            mockMvc.perform(post("/api/auth/register")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(req)))
                    .andExpect(status().isInternalServerError())
                    .andExpect(jsonPath("$.details").value("Внутренняя ошибка сервера"));
        }
    }

    @Nested
    @DisplayName("POST /api/auth/login")
    class LoginEndpointTests {

        @Test
        void returns200WithTokenWhenValid() throws Exception {
            LoginRequest req = new LoginRequest();
            req.setEmail("user@example.com");
            req.setPassword("password123");
            when(authService.login(any(LoginRequest.class))).thenReturn(new AuthResponse("login-jwt"));

            mockMvc.perform(post("/api/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(req)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.token").value("login-jwt"));
        }

        @Test
        void returns400WhenCredentialsBlank() throws Exception {
            LoginRequest req = new LoginRequest();
            req.setEmail(" ");
            req.setPassword("");

            mockMvc.perform(post("/api/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(req)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.details", containsString("не может быть пустым")));

            verifyNoInteractions(authService);
        }

        @Test
        void returns400WhenWrongPassword() throws Exception {
            LoginRequest req = new LoginRequest();
            req.setEmail("user@example.com");
            req.setPassword("wrong");
            when(authService.login(any(LoginRequest.class)))
                    .thenThrow(new IllegalArgumentException("Неверный пароль"));

            mockMvc.perform(post("/api/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(req)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.details").value("Неверный пароль"));
        }
    }

    @Nested
    @DisplayName("PATCH /internal/users/{id}/role")
    class UpdateRoleEndpointTests {

        @Test
        void returns204WhenSecretAndRoleValid() throws Exception {
            mockMvc.perform(patch("/internal/users/5/role")
                            .header("X-Internal-Secret", INTERNAL_SECRET)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new UpdateRoleRequest(User.Role.STAFF))))
                    .andExpect(status().isNoContent());

            verify(authService).updateUserRole(5L, User.Role.STAFF);
        }

        @Test
        void returns403WhenSecretMissing() throws Exception {
            mockMvc.perform(patch("/internal/users/5/role")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new UpdateRoleRequest(User.Role.STAFF))))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.details").value("Недостаточно прав для внутреннего запроса"));

            verifyNoInteractions(authService);
        }

        @Test
        void returns403WhenSecretInvalid() throws Exception {
            mockMvc.perform(patch("/internal/users/5/role")
                            .header("X-Internal-Secret", "wrong-secret")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new UpdateRoleRequest(User.Role.STAFF))))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.details").value("Недостаточно прав для внутреннего запроса"));

            verifyNoInteractions(authService);
        }

        @Test
        void returns400WhenRoleIsNull() throws Exception {
            mockMvc.perform(patch("/internal/users/5/role")
                            .header("X-Internal-Secret", INTERNAL_SECRET)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"role\": null}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.details").value("Роль не может быть пустой"));

            verifyNoInteractions(authService);
        }

        @Test
        void returns400WhenRoleEnumInvalid() throws Exception {
            mockMvc.perform(patch("/internal/users/5/role")
                            .header("X-Internal-Secret", INTERNAL_SECRET)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"role\": \"SUPERADMIN\"}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.details").value("Некорректное тело запроса"));

            verifyNoInteractions(authService);
        }

        @Test
        void returns403WhenServiceRejectsOwnerModification() throws Exception {
            doThrow(new AccessDeniedException("Нельзя изменить роль OWNER"))
                    .when(authService).updateUserRole(1L, User.Role.ADMIN);

            mockMvc.perform(patch("/internal/users/1/role")
                            .header("X-Internal-Secret", INTERNAL_SECRET)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new UpdateRoleRequest(User.Role.ADMIN))))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.details").value("Нельзя изменить роль OWNER"));
        }

        @Test
        void returns400WhenUserNotFound() throws Exception {
            doThrow(new IllegalArgumentException("Пользователь не найден"))
                    .when(authService).updateUserRole(999L, User.Role.STAFF);

            mockMvc.perform(patch("/internal/users/999/role")
                            .header("X-Internal-Secret", INTERNAL_SECRET)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new UpdateRoleRequest(User.Role.STAFF))))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.details").value("Пользователь не найден"));
        }
    }

    @Nested
    @DisplayName("DELETE /internal/users/{id}")
    class DeleteUserEndpointTests {

        @Test
        void returns204WhenSecretValid() throws Exception {
            mockMvc.perform(delete("/internal/users/8")
                            .header("X-Internal-Secret", INTERNAL_SECRET))
                    .andExpect(status().isNoContent());

            verify(authService).deleteUser(8L);
        }

        @Test
        void returns403WhenSecretMissing() throws Exception {
            mockMvc.perform(delete("/internal/users/8"))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.details").value("Недостаточно прав для внутреннего запроса"));

            verifyNoInteractions(authService);
        }

        @Test
        void returns403WhenSecretInvalid() throws Exception {
            mockMvc.perform(delete("/internal/users/8")
                            .header("X-Internal-Secret", "wrong"))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.details").value("Недостаточно прав для внутреннего запроса"));

            verifyNoInteractions(authService);
        }

        @Test
        void returns403WhenDeletingOwner() throws Exception {
            doThrow(new AccessDeniedException("Нельзя удалить аккаунт OWNER"))
                    .when(authService).deleteUser(1L);

            mockMvc.perform(delete("/internal/users/1")
                            .header("X-Internal-Secret", INTERNAL_SECRET))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.details").value("Нельзя удалить аккаунт OWNER"));
        }

        @Test
        void returns400WhenUserNotFound() throws Exception {
            doThrow(new IllegalArgumentException("Пользователь не найден"))
                    .when(authService).deleteUser(999L);

            mockMvc.perform(delete("/internal/users/999")
                            .header("X-Internal-Secret", INTERNAL_SECRET))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.details").value("Пользователь не найден"));
        }
    }

    @Test
    void rejectsInternalCallWhenConfiguredSecretIsBlank() throws Exception {
        MockMvc standaloneMvc = MockMvcBuilders
                .standaloneSetup(new AuthController(authService, "   "))
                .build();

        standaloneMvc.perform(delete("/internal/users/8")
                        .header("X-Internal-Secret", "   "))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.details").value("Недостаточно прав для внутреннего запроса"));

        verifyNoInteractions(authService);
    }

    @Test
    void blocksUnpermittedEndpointViaSecurityConfig() throws Exception {
        mockMvc.perform(get("/api/auth/unknown"))
                .andExpect(status().isForbidden());
    }
}