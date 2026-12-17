package com.marketapp.auth.controller;

import com.marketapp.auth.dto.AuthResponse;
import com.marketapp.auth.dto.ErrorResponse;
import com.marketapp.auth.dto.LoginRequest;
import com.marketapp.auth.dto.RegisterRequest;
import com.marketapp.auth.dto.UpdateRoleRequest;
import com.marketapp.auth.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.support.DefaultMessageSourceResolvable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;

import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final String internalSecret;

    public AuthController(AuthService authService,
                          @Value("${internal.secret:}") String internalSecret) {
        this.authService = authService;
        this.internalSecret = internalSecret;
    }

    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest request) {
        AuthResponse response = authService.register(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
        AuthResponse response = authService.login(request);
        return ResponseEntity.ok(response);
    }

    @PatchMapping("/internal/users/{id}/role")
    public ResponseEntity<Void> updateUserRole(
            @RequestHeader(value = "X-Internal-Secret", required = false) String secret,
            @PathVariable Long id,
            @Valid @RequestBody UpdateRoleRequest request) {
        verifyInternalSecret(secret);
        authService.updateUserRole(id, request.getRole());
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/internal/users/{id}")
    public ResponseEntity<Void> deleteUser(
            @RequestHeader(value = "X-Internal-Secret", required = false) String secret,
            @PathVariable Long id) {
        verifyInternalSecret(secret);
        authService.deleteUser(id);
        return ResponseEntity.noContent().build();
    }

    private void verifyInternalSecret(String secret) {
        if (internalSecret == null || internalSecret.isBlank() || !internalSecret.equals(secret)) {
            throw new AccessDeniedException("Недостаточно прав для внутреннего запроса");
        }
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorResponse> handleForbidden(AccessDeniedException ex) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(new ErrorResponse(ex.getMessage()));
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

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpected(Exception ex) {
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(new ErrorResponse("Внутренняя ошибка сервера"));
    }
}
