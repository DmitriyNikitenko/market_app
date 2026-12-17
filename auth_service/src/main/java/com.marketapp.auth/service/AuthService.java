package com.marketapp.auth.service;

import com.marketapp.auth.dto.AuthResponse;
import com.marketapp.auth.dto.LoginRequest;
import com.marketapp.auth.dto.RegisterRequest;
import com.marketapp.auth.entity.User;
import com.marketapp.auth.repository.UserRepository;
import com.marketapp.auth.security.JwtUtil;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;
    private final String ownerEmail;

    public AuthService(UserRepository userRepository,
                       PasswordEncoder passwordEncoder,
                       JwtUtil jwtUtil,
                       @Value("${owners.email:}") String ownerEmail) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtUtil = jwtUtil;
        this.ownerEmail = ownerEmail;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        if (userRepository.existsByEmail(request.getEmail())) {
            throw new IllegalArgumentException("Пользователь с таким email уже существует");
        }

        String hashedPassword = passwordEncoder.encode(request.getPassword());
        User user = new User(request.getEmail(), hashedPassword);

        if (isOwnerEmail(request.getEmail())) {
            user.setRole(User.Role.OWNER);
        }

        User savedUser = userRepository.save(user);

        String token = jwtUtil.generateToken(savedUser.getId(), savedUser.getEmail(), savedUser.getRole());
        return new AuthResponse(token);
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        User user = userRepository.findByEmail(request.getEmail())
                .orElseThrow(() -> new IllegalArgumentException("Неверный email"));

        if (!passwordEncoder.matches(request.getPassword(), user.getPassword())) {
            throw new IllegalArgumentException("Неверный пароль");
        }

        String token = jwtUtil.generateToken(user.getId(), user.getEmail(), user.getRole());
        return new AuthResponse(token);
    }

    @Transactional
    public void updateUserRole(Long userId, User.Role newRole) {
        if (newRole == null) {
            throw new IllegalArgumentException("Роль не может быть пустой");
        }
        if (newRole == User.Role.OWNER) {
            throw new AccessDeniedException("Нельзя назначить роль OWNER");
        }

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("Пользователь не найден"));

        if (user.getRole() == User.Role.OWNER) {
            throw new AccessDeniedException("Нельзя изменить роль OWNER");
        }

        user.setRole(newRole);
        userRepository.save(user);
    }

    @Transactional
    public void deleteUser(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("Пользователь не найден"));

        if (user.getRole() == User.Role.OWNER) {
            throw new AccessDeniedException("Нельзя удалить аккаунт OWNER");
        }

        userRepository.delete(user);
    }

    private boolean isOwnerEmail(String email) {
        return ownerEmail != null
                && !ownerEmail.isBlank()
                && email != null
                && email.trim().equals(ownerEmail.trim());
    }
}
