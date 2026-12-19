package com.marketapp.user.controller;

import com.marketapp.user.dto.CreateUserRequest;
import com.marketapp.user.dto.UpdateProfileRequest;
import com.marketapp.user.dto.UserDto;
import com.marketapp.user.entity.UserProfile;
import com.marketapp.user.entity.UserProfile.Role;
import com.marketapp.user.exception.ExternalServiceException;
import com.marketapp.user.exception.ForbiddenException;
import com.marketapp.user.service.UserService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(UserController.class)
class UserControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private UserService userService;

    private UserDto sampleUserDto(Long id, String email, Role role) {
        return sampleUserDto(id, email, "Ivan", "Petrov", "+7 999 123 45 67", role);
    }

    private UserDto sampleUserDto(Long id, String email, String firstName, String lastName, String phone, Role role) {
        return new UserDto(id, email, firstName, lastName, phone, role);
    }

    // --- /api/users/me ---

    @Test
    @DisplayName("GET /api/users/me — передаёт заголовки в UserService и возвращает 200")
    void getMe_returnsProfile() throws Exception {
        UserDto dto = sampleUserDto(10L, "user@test.com", Role.USER);
        when(userService.getOrCreate(10L, "user@test.com", "USER")).thenReturn(dto);

        mockMvc.perform(get("/api/users/me")
                        .header("X-User-Id", "10")
                        .header("X-User-Email", "user@test.com")
                        .header("X-User-Role", "USER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(10))
                .andExpect(jsonPath("$.email").value("user@test.com"))
                .andExpect(jsonPath("$.role").value("USER"));

        verify(userService).getOrCreate(10L, "user@test.com", "USER");
    }

    @Test
    @DisplayName("GET /api/users/me — работает без опционального заголовка X-User-Role")
    void getMe_withoutRoleHeader_passesNullRole() throws Exception {
        UserDto dto = sampleUserDto(10L, "user@test.com", Role.USER);
        when(userService.getOrCreate(10L, "user@test.com", null)).thenReturn(dto);

        mockMvc.perform(get("/api/users/me")
                        .header("X-User-Id", "10")
                        .header("X-User-Email", "user@test.com"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(10));

        verify(userService).getOrCreate(10L, "user@test.com", null);
    }

    @Test
    @DisplayName("PUT /api/users/me — обновляет профиль и возвращает 200")
    void updateMe_validPayload_returns200() throws Exception {
        UserDto updated = sampleUserDto(10L, "user@test.com", "Alex", "Petrov", "+7 999 000 11 22", Role.USER);
        when(userService.updateProfile(eq(10L), eq("user@test.com"), eq("USER"), any(UpdateProfileRequest.class)))
                .thenReturn(updated);

        String body = """
                {
                  "firstName": "Alex",
                  "lastName": "Petrov",
                  "phone": "+7 999 000 11 22"
                }
                """;

        mockMvc.perform(put("/api/users/me")
                        .header("X-User-Id", "10")
                        .header("X-User-Email", "user@test.com")
                        .header("X-User-Role", "USER")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Alex"));

        verify(userService).updateProfile(eq(10L), eq("user@test.com"), eq("USER"), any(UpdateProfileRequest.class));
    }

    @Test
    @DisplayName("PUT /api/users/me — невалидный телефон и длина имени возвращают 400 с details через '; '")
    void updateMe_invalidPayload_returns400() throws Exception {
        String tooLongName = "A".repeat(51);
        String body = """
                {
                  "firstName": "%s",
                  "phone": "invalid-phone!"
                }
                """.formatted(tooLongName);

        mockMvc.perform(put("/api/users/me")
                        .header("X-User-Id", "10")
                        .header("X-User-Email", "user@test.com")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details").value(containsString("; ")));

        verifyNoInteractions(userService);
    }

    @Test
    @DisplayName("DELETE /api/users/me — удаляет свой аккаунт и возвращает 204")
    void deleteMe_returns204() throws Exception {
        doNothing().when(userService).deleteUser(10L, "USER", 10L);

        mockMvc.perform(delete("/api/users/me")
                        .header("X-User-Id", "10")
                        .header("X-User-Role", "USER"))
                .andExpect(status().isNoContent());

        verify(userService).deleteUser(10L, "USER", 10L);
    }

    // --- Списочные GET-эндпоинты ---

    @Test
    @DisplayName("GET /api/users без query roles — передаёт null в getAllUsers")
    void getAllUsers_withoutRolesParam_returns200() throws Exception {
        when(userService.getAllUsers(1L, "ADMIN", null))
                .thenReturn(List.of(
                        sampleUserDto(1L, "admin@test.com", Role.ADMIN),
                        sampleUserDto(2L, "user@test.com", Role.USER)
                ));

        mockMvc.perform(get("/api/users")
                        .header("X-User-Id", "1")
                        .header("X-User-Role", "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].id").value(1))
                .andExpect(jsonPath("$[1].id").value(2));

        verify(userService).getAllUsers(1L, "ADMIN", null);
    }

    @Test
    @DisplayName("GET /api/users?roles=STAFF — передаёт список из одной роли в getAllUsers")
    void getUsers_withSingleRoleParam_returnsFilteredList() throws Exception {
        when(userService.getAllUsers(1L, "ADMIN", List.of(Role.STAFF)))
                .thenReturn(List.of(sampleUserDto(3L, "staff@test.com", Role.STAFF)));

        mockMvc.perform(get("/api/users")
                        .param("roles", "STAFF")
                        .header("X-User-Id", "1")
                        .header("X-User-Role", "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].role").value("STAFF"));

        verify(userService).getAllUsers(1L, "ADMIN", List.of(Role.STAFF));
    }

    @Test
    @DisplayName("GET /api/users?roles=ADMIN,STAFF — передаёт список нескольких ролей в getAllUsers")
    void getUsers_withMultipleRolesParam_returnsFilteredList() throws Exception {
        when(userService.getAllUsers(1L, "OWNER", List.of(Role.ADMIN, Role.STAFF)))
                .thenReturn(List.of(
                        sampleUserDto(2L, "admin@test.com", Role.ADMIN),
                        sampleUserDto(3L, "staff@test.com", Role.STAFF)
                ));

        mockMvc.perform(get("/api/users")
                        .param("roles", "ADMIN,STAFF")
                        .header("X-User-Id", "1")
                        .header("X-User-Role", "OWNER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].role").value("ADMIN"))
                .andExpect(jsonPath("$[1].role").value("STAFF"));

        verify(userService).getAllUsers(1L, "OWNER", List.of(Role.ADMIN, Role.STAFF));
    }

    @Test
    @DisplayName("GET /api/users/admins — возвращает список ADMIN")
    void getAdmins_returns200() throws Exception {
        when(userService.getUsersByRole(1L, "OWNER", Role.ADMIN))
                .thenReturn(List.of(sampleUserDto(2L, "admin@test.com", Role.ADMIN)));

        mockMvc.perform(get("/api/users/admins")
                        .header("X-User-Id", "1")
                        .header("X-User-Role", "OWNER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].role").value("ADMIN"));

        verify(userService).getUsersByRole(1L, "OWNER", Role.ADMIN);
    }

    @Test
    @DisplayName("GET /api/users/staff — возвращает список STAFF")
    void getStaff_returns200() throws Exception {
        when(userService.getUsersByRole(1L, "ADMIN", Role.STAFF))
                .thenReturn(List.of(sampleUserDto(3L, "staff@test.com", Role.STAFF)));

        mockMvc.perform(get("/api/users/staff")
                        .header("X-User-Id", "1")
                        .header("X-User-Role", "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].role").value("STAFF"));

        verify(userService).getUsersByRole(1L, "ADMIN", Role.STAFF);
    }

    @Test
    @DisplayName("GET /api/users/admins-and-staff — возвращает ADMIN и STAFF")
    void getAdminsAndStaff_returns200() throws Exception {
        when(userService.getAdminsAndStaff(1L, "OWNER"))
                .thenReturn(List.of(
                        sampleUserDto(2L, "admin@test.com", Role.ADMIN),
                        sampleUserDto(3L, "staff@test.com", Role.STAFF)
                ));

        mockMvc.perform(get("/api/users/admins-and-staff")
                        .header("X-User-Id", "1")
                        .header("X-User-Role", "OWNER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)));

        verify(userService).getAdminsAndStaff(1L, "OWNER");
    }

    // --- CRUD по /api/users/{id} и /api/users ---

    @Test
    @DisplayName("GET /api/users/{id} — возвращает профиль пользователя")
    void getById_returns200() throws Exception {
        when(userService.getById(1L, "ADMIN", 20L))
                .thenReturn(sampleUserDto(20L, "target@test.com", Role.USER));

        mockMvc.perform(get("/api/users/20")
                        .header("X-User-Id", "1")
                        .header("X-User-Role", "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(20))
                .andExpect(jsonPath("$.email").value("target@test.com"));

        verify(userService).getById(1L, "ADMIN", 20L);
    }

    @Test
    @DisplayName("POST /api/users — валидный запрос возвращает 201 Created")
    void createUser_validPayload_returns201() throws Exception {
        UserDto created = sampleUserDto(50L, "new@test.com", "Ivan", "Petrov", "+79991234567", Role.STAFF);
        when(userService.createUser(eq(1L), eq("OWNER"), any(CreateUserRequest.class)))
                .thenReturn(created);

        String body = """
                {
                  "id": 50,
                  "email": "new@test.com",
                  "firstName": "Ivan",
                  "lastName": "Petrov",
                  "phone": "+79991234567",
                  "role": "STAFF"
                }
                """;

        mockMvc.perform(post("/api/users")
                        .header("X-User-Id", "1")
                        .header("X-User-Role", "OWNER")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(50))
                .andExpect(jsonPath("$.role").value("STAFF"));

        verify(userService).createUser(eq(1L), eq("OWNER"), any(CreateUserRequest.class));
    }

    @Test
    @DisplayName("POST /api/users — отсутствие id и невалидный email возвращают 400")
    void createUser_invalidPayload_returns400() throws Exception {
        String body = """
                {
                  "email": "not-an-email",
                  "phone": "abc"
                }
                """;

        mockMvc.perform(post("/api/users")
                        .header("X-User-Id", "1")
                        .header("X-User-Role", "OWNER")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details").value(containsString("; ")));

        verifyNoInteractions(userService);
    }

    @Test
    @DisplayName("PUT /api/users/{id} — обновляет профиль пользователя от имени админа")
    void updateUserByAdmin_validPayload_returns200() throws Exception {
        UserDto updated = sampleUserDto(20L, "target@test.com", "Ivan", "Sidorov", "89991112233", Role.USER);
        when(userService.updateUserByAdmin(eq(1L), eq("ADMIN"), eq(20L), any(UpdateProfileRequest.class)))
                .thenReturn(updated);

        String body = """
                {
                  "lastName": "Sidorov",
                  "phone": "89991112233"
                }
                """;

        mockMvc.perform(put("/api/users/20")
                        .header("X-User-Id", "1")
                        .header("X-User-Role", "ADMIN")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lastName").value("Sidorov"));

        verify(userService).updateUserByAdmin(eq(1L), eq("ADMIN"), eq(20L), any(UpdateProfileRequest.class));
    }

    @Test
    @DisplayName("PATCH /api/users/{id}/role — обновляет роль и возвращает 200")
    void updateUserRole_validPayload_returns200() throws Exception {
        UserDto updated = sampleUserDto(20L, "target@test.com", Role.STAFF);
        when(userService.updateUserRole(1L, "ADMIN", 20L, Role.STAFF)).thenReturn(updated);

        mockMvc.perform(patch("/api/users/20/role")
                        .header("X-User-Id", "1")
                        .header("X-User-Role", "ADMIN")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "role": "STAFF" }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("STAFF"));

        verify(userService).updateUserRole(1L, "ADMIN", 20L, Role.STAFF);
    }

    @Test
    @DisplayName("PATCH /api/users/{id}/role — null role возвращает 400")
    void updateUserRole_nullRole_returns400() throws Exception {
        mockMvc.perform(patch("/api/users/20/role")
                        .header("X-User-Id", "1")
                        .header("X-User-Role", "ADMIN")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details").isNotEmpty());

        verifyNoInteractions(userService);
    }

    @Test
    @DisplayName("DELETE /api/users/{id} — удаляет пользователя и возвращает 204")
    void deleteUserById_returns204() throws Exception {
        doNothing().when(userService).deleteUser(1L, "OWNER", 20L);

        mockMvc.perform(delete("/api/users/20")
                        .header("X-User-Id", "1")
                        .header("X-User-Role", "OWNER"))
                .andExpect(status().isNoContent());

        verify(userService).deleteUser(1L, "OWNER", 20L);
    }

    // --- Обработка исключений (@ExceptionHandler) ---

    @Test
    @DisplayName("Нечитаемый JSON -> 400 'Некорректное тело запроса'")
    void malformedJson_returns400() throws Exception {
        mockMvc.perform(put("/api/users/me")
                        .header("X-User-Id", "10")
                        .header("X-User-Email", "user@test.com")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{broken json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details").value("Некорректное тело запроса"));

        verifyNoInteractions(userService);
    }

    @Test
    @DisplayName("Некорректное enum-значение роли в JSON -> 400 'Некорректное тело запроса'")
    void invalidRoleEnumInJson_returns400() throws Exception {
        mockMvc.perform(patch("/api/users/20/role")
                        .header("X-User-Id", "1")
                        .header("X-User-Role", "OWNER")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "role": "SUPERADMIN" }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details").value("Некорректное тело запроса"));

        verifyNoInteractions(userService);
    }

    @Test
    @DisplayName("ForbiddenException -> 403 с текстом ошибки в details")
    void forbiddenException_returns403() throws Exception {
        when(userService.getAllUsers(10L, "USER", null))
                .thenThrow(new ForbiddenException("Недостаточно прав"));

        mockMvc.perform(get("/api/users")
                        .header("X-User-Id", "10")
                        .header("X-User-Role", "USER"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.details").value("Недостаточно прав"));
    }

    @Test
    @DisplayName("IllegalArgumentException -> 400 с текстом ошибки в details")
    void illegalArgumentException_returns400() throws Exception {
        when(userService.getById(1L, "ADMIN", 999L))
                .thenThrow(new IllegalArgumentException("Пользователь не найден"));

        mockMvc.perform(get("/api/users/999")
                        .header("X-User-Id", "1")
                        .header("X-User-Role", "ADMIN"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details").value("Пользователь не найден"));
    }

    @Test
    @DisplayName("ExternalServiceException -> 502 Bad Gateway")
    void externalServiceException_returns502() throws Exception {
        doThrow(new ExternalServiceException("auth_service недоступен"))
                .when(userService).deleteUser(1L, "OWNER", 20L);

        mockMvc.perform(delete("/api/users/20")
                        .header("X-User-Id", "1")
                        .header("X-User-Role", "OWNER"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.details").value("auth_service недоступен"));
    }

    @Test
    @DisplayName("Неожиданное исключение -> 500 'Внутренняя ошибка сервера'")
    void unexpectedException_returns500() throws Exception {
        when(userService.getById(eq(1L), isNull(), eq(20L)))
                .thenThrow(new RuntimeException("DB connection lost"));

        mockMvc.perform(get("/api/users/20")
                        .header("X-User-Id", "1"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.details").value("Внутренняя ошибка сервера"));
    }
}