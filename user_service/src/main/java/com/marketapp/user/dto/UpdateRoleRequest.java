package com.marketapp.user.dto;

import com.marketapp.user.entity.UserProfile;
import jakarta.validation.constraints.NotNull;

public class UpdateRoleRequest {

    @NotNull(message = "Роль не может быть пустой")
    private UserProfile.Role role;

    public UpdateRoleRequest() {
    }

    public UpdateRoleRequest(UserProfile.Role role) {
        this.role = role;
    }

    public UserProfile.Role getRole() {
        return role;
    }

    public void setRole(UserProfile.Role role) {
        this.role = role;
    }
}