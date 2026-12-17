package com.marketapp.auth.dto;

import com.marketapp.auth.entity.User;
import jakarta.validation.constraints.NotNull;

public class UpdateRoleRequest {

    @NotNull(message = "Роль не может быть пустой")
    private User.Role role;

    public UpdateRoleRequest() {
    }

    public UpdateRoleRequest(User.Role role) {
        this.role = role;
    }

    public User.Role getRole() {
        return role;
    }

    public void setRole(User.Role role) {
        this.role = role;
    }
}
