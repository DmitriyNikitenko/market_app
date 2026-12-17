package com.marketapp.user.controller;

import com.marketapp.user.dto.CreateUserRequest;
import com.marketapp.user.dto.ErrorResponse;
import com.marketapp.user.dto.UpdateProfileRequest;
import com.marketapp.user.dto.UpdateRoleRequest;
import com.marketapp.user.dto.UserDto;
import com.marketapp.user.entity.UserProfile;
import com.marketapp.user.exception.ExternalServiceException;
import com.marketapp.user.exception.ForbiddenException;
import com.marketapp.user.service.UserService;
import jakarta.validation.Valid;
import org.springframework.context.support.DefaultMessageSourceResolvable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping("/me")
    public ResponseEntity<UserDto> getCurrentUser(
            @RequestHeader("X-User-Id") Long userId,
            @RequestHeader("X-User-Email") String email,
            @RequestHeader(value = "X-User-Role", required = false) String role) {
        return ResponseEntity.ok(userService.getOrCreate(userId, email, role));
    }

    @PutMapping("/me")
    public ResponseEntity<UserDto> updateCurrentUser(
            @RequestHeader("X-User-Id") Long userId,
            @RequestHeader("X-User-Email") String email,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @Valid @RequestBody UpdateProfileRequest request) {
        return ResponseEntity.ok(userService.updateProfile(userId, email, role, request));
    }

    @DeleteMapping("/me")
    public ResponseEntity<Void> deleteCurrentUser(
            @RequestHeader("X-User-Id") Long userId,
            @RequestHeader(value = "X-User-Role", required = false) String role) {
        userService.deleteUser(userId, role, userId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping
    public ResponseEntity<List<UserDto>> getAllUsers(
            @RequestHeader("X-User-Id") Long callerId,
            @RequestHeader(value = "X-User-Role", required = false) String callerRole,
            @RequestParam(value = "roles", required = false) List<UserProfile.Role> roles) {
        return ResponseEntity.ok(userService.getAllUsers(callerId, callerRole, roles));
    }

    @GetMapping("/admins")
    public ResponseEntity<List<UserDto>> getAdmins(
            @RequestHeader("X-User-Id") Long callerId,
            @RequestHeader(value = "X-User-Role", required = false) String callerRole) {
        return ResponseEntity.ok(userService.getUsersByRole(callerId, callerRole, UserProfile.Role.ADMIN));
    }

    @GetMapping("/staff")
    public ResponseEntity<List<UserDto>> getStaff(
            @RequestHeader("X-User-Id") Long callerId,
            @RequestHeader(value = "X-User-Role", required = false) String callerRole) {
        return ResponseEntity.ok(userService.getUsersByRole(callerId, callerRole, UserProfile.Role.STAFF));
    }

    @GetMapping("/admins-and-staff")
    public ResponseEntity<List<UserDto>> getAdminsAndStaff(
            @RequestHeader("X-User-Id") Long callerId,
            @RequestHeader(value = "X-User-Role", required = false) String callerRole) {
        return ResponseEntity.ok(userService.getAdminsAndStaff(callerId, callerRole));
    }

    @GetMapping("/{id}")
    public ResponseEntity<UserDto> getUserById(
            @RequestHeader("X-User-Id") Long callerId,
            @RequestHeader(value = "X-User-Role", required = false) String callerRole,
            @PathVariable Long id) {
        return ResponseEntity.ok(userService.getById(callerId, callerRole, id));
    }

    @PostMapping
    public ResponseEntity<UserDto> createUser(
            @RequestHeader("X-User-Id") Long callerId,
            @RequestHeader(value = "X-User-Role", required = false) String callerRole,
            @Valid @RequestBody CreateUserRequest request) {
        UserDto created = userService.createUser(callerId, callerRole, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PutMapping("/{id}")
    public ResponseEntity<UserDto> updateUserById(
            @RequestHeader("X-User-Id") Long callerId,
            @RequestHeader(value = "X-User-Role", required = false) String callerRole,
            @PathVariable Long id,
            @Valid @RequestBody UpdateProfileRequest request) {
        return ResponseEntity.ok(userService.updateUserByAdmin(callerId, callerRole, id, request));
    }

    @PatchMapping("/{id}/role")
    public ResponseEntity<UserDto> updateUserRole(
            @RequestHeader("X-User-Id") Long callerId,
            @RequestHeader(value = "X-User-Role", required = false) String callerRole,
            @PathVariable Long id,
            @Valid @RequestBody UpdateRoleRequest request) {
        return ResponseEntity.ok(userService.updateUserRole(callerId, callerRole, id, request.getRole()));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteUserById(
            @RequestHeader("X-User-Id") Long callerId,
            @RequestHeader(value = "X-User-Role", required = false) String callerRole,
            @PathVariable Long id) {
        userService.deleteUser(callerId, callerRole, id);
        return ResponseEntity.noContent().build();
    }

    @ExceptionHandler(ForbiddenException.class)
    public ResponseEntity<ErrorResponse> handleForbidden(ForbiddenException ex) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(new ErrorResponse(ex.getMessage()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ErrorResponse> handleBadRequest(IllegalArgumentException ex) {
        return ResponseEntity.badRequest().body(new ErrorResponse(ex.getMessage()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException ex) {
        String message = ex.getBindingResult().getFieldErrors().stream()
                .map(DefaultMessageSourceResolvable::getDefaultMessage)
                .collect(Collectors.joining("; "));
        return ResponseEntity.badRequest().body(new ErrorResponse(message));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleUnreadableBody(HttpMessageNotReadableException ex) {
        return ResponseEntity.badRequest().body(new ErrorResponse("Некорректное тело запроса"));
    }

    @ExceptionHandler(ExternalServiceException.class)
    public ResponseEntity<ErrorResponse> handleExternalService(ExternalServiceException ex) {
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(new ErrorResponse(ex.getMessage()));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpected(Exception ex) {
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(new ErrorResponse("Внутренняя ошибка сервера"));
    }
}