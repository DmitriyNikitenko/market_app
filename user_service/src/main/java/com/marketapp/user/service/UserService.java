package com.marketapp.user.service;

import com.marketapp.user.client.InternalServiceClient;
import com.marketapp.user.dto.CreateUserRequest;
import com.marketapp.user.dto.UpdateProfileRequest;
import com.marketapp.user.dto.UserDto;
import com.marketapp.user.entity.UserProfile;
import com.marketapp.user.exception.ForbiddenException;
import com.marketapp.user.repository.UserProfileRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class UserService {

    private final UserProfileRepository userProfileRepository;
    private final InternalServiceClient internalServiceClient;

    public UserService(UserProfileRepository userProfileRepository,
                       InternalServiceClient internalServiceClient) {
        this.userProfileRepository = userProfileRepository;
        this.internalServiceClient = internalServiceClient;
    }

    @Transactional
    public UserDto getOrCreate(Long userId, String email, String roleHeader) {
        UserProfile.Role headerRole = parseRoleOrDefault(roleHeader, UserProfile.Role.USER);
        UserProfile profile = userProfileRepository.findById(userId)
                .orElseGet(() -> userProfileRepository.save(new UserProfile(userId, email, headerRole)));

        if (headerRole == UserProfile.Role.OWNER && profile.getRole() != UserProfile.Role.OWNER) {
            profile.setRole(UserProfile.Role.OWNER);
            profile = userProfileRepository.save(profile);
        }

        return toDto(profile);
    }

    @Transactional
    public UserDto updateProfile(Long userId, String email, String roleHeader, UpdateProfileRequest request) {
        UserProfile.Role headerRole = parseRoleOrDefault(roleHeader, UserProfile.Role.USER);
        UserProfile profile = userProfileRepository.findById(userId)
                .orElseGet(() -> new UserProfile(userId, email, headerRole));

        applyProfileUpdates(profile, request);

        UserProfile saved = userProfileRepository.save(profile);
        return toDto(saved);
    }

    @Transactional(readOnly = true)
    public UserDto getById(Long callerId, String callerRoleHeader, Long targetId) {
        if (!callerId.equals(targetId)) {
            requireAdminOrOwner(resolveCallerRole(callerId, callerRoleHeader));
        }

        UserProfile profile = findProfileOrThrow(targetId);
        return toDto(profile);
    }

    @Transactional(readOnly = true)
    public List<UserDto> getAllUsers(Long callerId, String callerRoleHeader, List<UserProfile.Role> roles) {
        requireAdminOrOwner(resolveCallerRole(callerId, callerRoleHeader));

        List<UserProfile> profiles = (roles == null || roles.isEmpty())
                ? userProfileRepository.findAll()
                : userProfileRepository.findByRoleIn(roles);

        return profiles.stream().map(this::toDto).toList();
    }

    @Transactional(readOnly = true)
    public List<UserDto> getUsersByRole(Long callerId, String callerRoleHeader, UserProfile.Role role) {
        requireAdminOrOwner(resolveCallerRole(callerId, callerRoleHeader));
        return userProfileRepository.findByRole(role).stream().map(this::toDto).toList();
    }

    @Transactional(readOnly = true)
    public List<UserDto> getAdminsAndStaff(Long callerId, String callerRoleHeader) {
        requireAdminOrOwner(resolveCallerRole(callerId, callerRoleHeader));
        return userProfileRepository.findByRoleIn(List.of(UserProfile.Role.ADMIN, UserProfile.Role.STAFF))
                .stream()
                .map(this::toDto)
                .toList();
    }

    @Transactional
    public UserDto createUser(Long callerId, String callerRoleHeader, CreateUserRequest request) {
        UserProfile.Role callerRole = resolveCallerRole(callerId, callerRoleHeader);
        requireAdminOrOwner(callerRole);

        UserProfile.Role targetRole = request.getRole() != null ? request.getRole() : UserProfile.Role.USER;
        if (targetRole == UserProfile.Role.OWNER) {
            throw new ForbiddenException("Нельзя создать пользователя с ролью OWNER");
        }
        if (callerRole == UserProfile.Role.ADMIN && targetRole == UserProfile.Role.ADMIN) {
            throw new ForbiddenException("Администратор не может создавать других администраторов");
        }
        if (userProfileRepository.existsById(request.getId())) {
            throw new IllegalArgumentException("Профиль с идентификатором " + request.getId() + " уже существует");
        }
        if (userProfileRepository.existsByEmail(request.getEmail())) {
            throw new IllegalArgumentException("Профиль с таким email уже существует");
        }

        UserProfile profile = new UserProfile(request.getId(), request.getEmail(), targetRole);
        profile.setFirstName(request.getFirstName());
        profile.setLastName(request.getLastName());
        profile.setPhone(request.getPhone());

        return toDto(userProfileRepository.save(profile));
    }

    @Transactional
    public UserDto updateUserByAdmin(Long callerId, String callerRoleHeader, Long targetId, UpdateProfileRequest request) {
        UserProfile.Role callerRole = resolveCallerRole(callerId, callerRoleHeader);
        requireAdminOrOwner(callerRole);

        UserProfile target = findProfileOrThrow(targetId);

        if (callerRole == UserProfile.Role.ADMIN && !callerId.equals(targetId)
                && (target.getRole() == UserProfile.Role.ADMIN || target.getRole() == UserProfile.Role.OWNER)) {
            throw new ForbiddenException("Администратор может редактировать только профили USER и STAFF");
        }

        applyProfileUpdates(target, request);
        return toDto(userProfileRepository.save(target));
    }

    @Transactional
    public UserDto updateUserRole(Long callerId, String callerRoleHeader, Long targetId, UserProfile.Role newRole) {
        if (newRole == null) {
            throw new IllegalArgumentException("Роль не может быть пустой");
        }
        if (newRole == UserProfile.Role.OWNER) {
            throw new ForbiddenException("Роль OWNER уникальна и не может быть назначена");
        }

        UserProfile.Role callerRole = resolveCallerRole(callerId, callerRoleHeader);
        requireAdminOrOwner(callerRole);

        UserProfile target = findProfileOrThrow(targetId);

        if (target.getRole() == UserProfile.Role.OWNER) {
            throw new ForbiddenException("Нельзя изменить роль пользователя OWNER");
        }

        if (callerRole == UserProfile.Role.OWNER) {
            if (callerId.equals(targetId)) {
                throw new ForbiddenException("OWNER не может изменить собственную роль");
            }
        } else if (callerRole == UserProfile.Role.ADMIN) {
            boolean targetIsUserOrStaff = target.getRole() == UserProfile.Role.USER
                    || target.getRole() == UserProfile.Role.STAFF;
            boolean newRoleIsUserOrStaff = newRole == UserProfile.Role.USER
                    || newRole == UserProfile.Role.STAFF;

            if (!targetIsUserOrStaff) {
                throw new ForbiddenException("Администратор может менять роли только пользователям USER и STAFF");
            }
            if (!newRoleIsUserOrStaff) {
                throw new ForbiddenException("Администратор может назначать только роли USER и STAFF");
            }
        }

        internalServiceClient.updateAuthUserRole(targetId, newRole);
        target.setRole(newRole);
        UserProfile saved = userProfileRepository.save(target);
        return toDto(saved);
    }

    @Transactional
    public void deleteUser(Long callerId, String callerRoleHeader, Long targetId) {
        UserProfile.Role callerRole = resolveCallerRole(callerId, callerRoleHeader);
        UserProfile target = findProfileOrThrow(targetId);

        if (target.getRole() == UserProfile.Role.OWNER) {
            throw new ForbiddenException("Нельзя удалить аккаунт OWNER");
        }

        if (!callerId.equals(targetId)) {
            if (callerRole == UserProfile.Role.ADMIN) {
                if (target.getRole() != UserProfile.Role.USER && target.getRole() != UserProfile.Role.STAFF) {
                    throw new ForbiddenException("Администратор может удалять только пользователей USER и STAFF");
                }
            } else if (callerRole != UserProfile.Role.OWNER) {
                throw new ForbiddenException("Вы можете удалить только свой собственный аккаунт");
            }
        }

        internalServiceClient.deleteOrderUserData(targetId);
        internalServiceClient.deleteAuthUser(targetId);
        userProfileRepository.delete(target);
    }

    private UserProfile findProfileOrThrow(Long id) {
        return userProfileRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Профиль с идентификатором " + id + " не найден"));
    }

    private void applyProfileUpdates(UserProfile profile, UpdateProfileRequest request) {
        if (request.getFirstName() != null) {
            profile.setFirstName(request.getFirstName());
        }
        if (request.getLastName() != null) {
            profile.setLastName(request.getLastName());
        }
        if (request.getPhone() != null) {
            profile.setPhone(request.getPhone());
        }
    }

    private UserProfile.Role resolveCallerRole(Long callerId, String roleHeader) {
        UserProfile.Role headerRole = parseRoleOrDefault(roleHeader, UserProfile.Role.USER);
        if (headerRole == UserProfile.Role.OWNER) {
            return UserProfile.Role.OWNER;
        }
        return userProfileRepository.findById(callerId)
                .map(UserProfile::getRole)
                .orElse(headerRole);
    }

    private UserProfile.Role parseRoleOrDefault(String roleHeader, UserProfile.Role defaultRole) {
        if (roleHeader == null || roleHeader.isBlank()) {
            return defaultRole;
        }
        try {
            return UserProfile.Role.valueOf(roleHeader.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            return defaultRole;
        }
    }

    private void requireAdminOrOwner(UserProfile.Role role) {
        if (role != UserProfile.Role.ADMIN && role != UserProfile.Role.OWNER) {
            throw new ForbiddenException("Недостаточно прав для выполнения операции");
        }
    }

    private UserDto toDto(UserProfile profile) {
        return new UserDto(
                profile.getId(),
                profile.getEmail(),
                profile.getFirstName(),
                profile.getLastName(),
                profile.getPhone(),
                profile.getRole()
        );
    }
}
