package com.marketapp.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public class RegisterRequest {

    @NotBlank(message = "Адрес электронной почты не может быть пустым.")
    @Email(
            regexp = "^[A-Za-z0-9._%+-]+@(?:[A-Za-z0-9-]+\\.)+[A-Za-z]{2,}$",
            message = "Неверный формат адреса электронной почты"
    )
    private String email;

    @NotBlank(message = "Пароль не может быть пустым.")
    @Size(min = 6, message = "Пароль должен содержать не менее 6 символов.")
    private String password;


    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }
}