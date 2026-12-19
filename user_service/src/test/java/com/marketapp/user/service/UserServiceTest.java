package com.marketapp.user.service;

import com.marketapp.user.client.InternalServiceClient;
import com.marketapp.user.dto.CreateUserRequest;
import com.marketapp.user.dto.UpdateProfileRequest;
import com.marketapp.user.dto.UserDto;
import com.marketapp.user.entity.UserProfile;
import com.marketapp.user.entity.UserProfile.Role;
import com.marketapp.user.exception.ExternalServiceException;
import com.marketapp.user.exception.ForbiddenException;
import com.marketapp.user.repository.UserProfileRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    private UserProfileRepository userProfileRepository;

    @Mock
    private InternalServiceClient internalServiceClient;

    @InjectMocks
    private UserService userService;

    // --- getOrCreate ---

    @Test
    void getOrCreate_createsNewProfileWithParsedRoleWhenAbsent() {
        when(userProfileRepository.findById(10L)).thenReturn(Optional.empty());
        when(userProfileRepository.save(any(UserProfile.class))).thenAnswer(inv -> inv.getArgument(0));

        UserDto result = userService.getOrCreate(10L, "staff@example.com", " staff ");

        assertThat(result.getId()).isEqualTo(10L);
        assertThat(result.getEmail()).isEqualTo("staff@example.com");
        assertThat(result.getRole()).isEqualTo(Role.STAFF);
        verify(userProfileRepository).save(any(UserProfile.class));
    }

    @Test
    void getOrCreate_fallsBackToUserRoleWhenHeaderInvalid() {
        when(userProfileRepository.findById(11L)).thenReturn(Optional.empty());
        when(userProfileRepository.save(any(UserProfile.class))).thenAnswer(inv -> inv.getArgument(0));

        UserDto result = userService.getOrCreate(11L, "u@example.com", "UNKNOWN_ROLE");

        assertThat(result.getRole()).isEqualTo(Role.USER);
    }

    @Test
    void getOrCreate_promotesExistingProfileToOwnerWhenHeaderIsOwner() {
        UserProfile existing = new UserProfile(1L, "owner@example.com", Role.USER);
        when(userProfileRepository.findById(1L)).thenReturn(Optional.of(existing));
        when(userProfileRepository.save(any(UserProfile.class))).thenAnswer(inv -> inv.getArgument(0));

        UserDto result = userService.getOrCreate(1L, "owner@example.com", "OWNER");

        assertThat(result.getRole()).isEqualTo(Role.OWNER);
        verify(userProfileRepository).save(existing);
    }

    @Test
    void getOrCreate_returnsExistingProfileWithoutSavingForNonOwnerHeader() {
        UserProfile existing = new UserProfile(2L, "admin@example.com", Role.ADMIN);
        when(userProfileRepository.findById(2L)).thenReturn(Optional.of(existing));

        UserDto result = userService.getOrCreate(2L, "admin@example.com", "USER");

        assertThat(result.getRole()).isEqualTo(Role.ADMIN);
        verify(userProfileRepository, never()).save(any());
    }

    // --- updateProfile ---

    @Test
    void updateProfile_updatesOnlyNonNullFieldsOnExistingProfile() {
        UserProfile existing = new UserProfile(5L, "user@example.com", Role.USER);
        existing.setFirstName("Иван");
        existing.setLastName("Петров");
        existing.setPhone("+79990001122");

        UpdateProfileRequest request = new UpdateProfileRequest();
        request.setFirstName("Дмитрий");
        // lastName и phone = null -> должны сохраниться старые значения

        when(userProfileRepository.findById(5L)).thenReturn(Optional.of(existing));
        when(userProfileRepository.save(any(UserProfile.class))).thenAnswer(inv -> inv.getArgument(0));

        UserDto result = userService.updateProfile(5L, "user@example.com", "USER", request);

        assertThat(result.getFirstName()).isEqualTo("Дмитрий");
        assertThat(result.getLastName()).isEqualTo("Петров");
        assertThat(result.getPhone()).isEqualTo("+79990001122");
    }

    @Test
    void updateProfile_createsProfileIfNotExists() {
        UpdateProfileRequest request = new UpdateProfileRequest();
        request.setFirstName("Анна");
        request.setPhone("89001234567");

        when(userProfileRepository.findById(6L)).thenReturn(Optional.empty());
        when(userProfileRepository.save(any(UserProfile.class))).thenAnswer(inv -> inv.getArgument(0));

        UserDto result = userService.updateProfile(6L, "anna@example.com", "USER", request);

        assertThat(result.getId()).isEqualTo(6L);
        assertThat(result.getFirstName()).isEqualTo("Анна");
        assertThat(result.getPhone()).isEqualTo("89001234567");
        assertThat(result.getRole()).isEqualTo(Role.USER);
    }

    // --- getById & list methods ---

    @Test
    void getById_allowsUserToReadOwnProfile() {
        UserProfile self = new UserProfile(10L, "self@example.com", Role.USER);
        when(userProfileRepository.findById(10L)).thenReturn(Optional.of(self));

        UserDto result = userService.getById(10L, "USER", 10L);

        assertThat(result.getEmail()).isEqualTo("self@example.com");
    }

    @Test
    void getById_deniesRegularUserReadingAnotherProfile() {
        UserProfile caller = new UserProfile(10L, "caller@example.com", Role.USER);
        when(userProfileRepository.findById(10L)).thenReturn(Optional.of(caller));

        assertThatThrownBy(() -> userService.getById(10L, "ADMIN", 20L))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void getById_allowsAdminReadingAnotherProfile() {
        UserProfile admin = new UserProfile(2L, "admin@example.com", Role.ADMIN);
        UserProfile target = new UserProfile(20L, "target@example.com", Role.USER);
        when(userProfileRepository.findById(2L)).thenReturn(Optional.of(admin));
        when(userProfileRepository.findById(20L)).thenReturn(Optional.of(target));

        UserDto result = userService.getById(2L, "ADMIN", 20L);

        assertThat(result.getId()).isEqualTo(20L);
    }

    @Test
    void getById_throwsIllegalArgumentWhenProfileMissing() {
        when(userProfileRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.getById(99L, "USER", 99L))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("99");
    }

    @Test
    void getAllUsers_returnsAllWhenRolesEmpty() {
        UserProfile u1 = new UserProfile(1L, "a@example.com", Role.USER);
        UserProfile u2 = new UserProfile(2L, "b@example.com", Role.STAFF);
        when(userProfileRepository.findAll()).thenReturn(List.of(u1, u2));

        List<UserDto> result = userService.getAllUsers(100L, "OWNER", List.of());

        assertThat(result).hasSize(2);
        verify(userProfileRepository).findAll();
        verify(userProfileRepository, never()).findByRoleIn(any());
    }

    @Test
    void getAllUsers_filtersByRolesWhenProvided() {
        UserProfile staff = new UserProfile(2L, "s@example.com", Role.STAFF);
        when(userProfileRepository.findByRoleIn(List.of(Role.STAFF))).thenReturn(List.of(staff));

        List<UserDto> result = userService.getAllUsers(100L, "OWNER", List.of(Role.STAFF));

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().getRole()).isEqualTo(Role.STAFF);
    }

    @Test
    void getAdminsAndStaff_queriesAdminAndStaffRoles() {
        UserProfile admin = new UserProfile(2L, "a@example.com", Role.ADMIN);
        when(userProfileRepository.findByRoleIn(List.of(Role.ADMIN, Role.STAFF))).thenReturn(List.of(admin));

        List<UserDto> result = userService.getAdminsAndStaff(1L, "OWNER");

        assertThat(result).hasSize(1);
        verify(userProfileRepository).findByRoleIn(List.of(Role.ADMIN, Role.STAFF));
    }

    @Test
    void getUsersByRole_deniesStaffCaller() {
        UserProfile staff = new UserProfile(3L, "s@example.com", Role.STAFF);
        when(userProfileRepository.findById(3L)).thenReturn(Optional.of(staff));

        assertThatThrownBy(() -> userService.getUsersByRole(3L, "STAFF", Role.USER))
                .isInstanceOf(ForbiddenException.class);
    }

    // --- createUser ---

    @Test
    void createUser_allowsOwnerToCreateAdmin() {
        CreateUserRequest request = new CreateUserRequest();
        request.setId(50L);
        request.setEmail("newadmin@example.com");
        request.setFirstName("Олег");
        request.setRole(Role.ADMIN);

        when(userProfileRepository.existsById(50L)).thenReturn(false);
        when(userProfileRepository.existsByEmail("newadmin@example.com")).thenReturn(false);
        when(userProfileRepository.save(any(UserProfile.class))).thenAnswer(inv -> inv.getArgument(0));

        UserDto result = userService.createUser(1L, "OWNER", request);

        assertThat(result.getId()).isEqualTo(50L);
        assertThat(result.getRole()).isEqualTo(Role.ADMIN);
        assertThat(result.getFirstName()).isEqualTo("Олег");
    }

    @Test
    void createUser_forbidsCreatingOwner() {
        CreateUserRequest request = new CreateUserRequest();
        request.setId(51L);
        request.setEmail("o2@example.com");
        request.setRole(Role.OWNER);

        assertThatThrownBy(() -> userService.createUser(1L, "OWNER", request))
                .isInstanceOf(ForbiddenException.class);
        verify(userProfileRepository, never()).save(any());
    }

    @Test
    void createUser_forbidsAdminCreatingAnotherAdmin() {
        UserProfile admin = new UserProfile(2L, "admin@example.com", Role.ADMIN);
        CreateUserRequest request = new CreateUserRequest();
        request.setId(52L);
        request.setEmail("admin2@example.com");
        request.setRole(Role.ADMIN);

        when(userProfileRepository.findById(2L)).thenReturn(Optional.of(admin));

        assertThatThrownBy(() -> userService.createUser(2L, "ADMIN", request))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void createUser_throwsOnDuplicateId() {
        CreateUserRequest request = new CreateUserRequest();
        request.setId(53L);
        request.setEmail("dup@example.com");
        request.setRole(Role.USER);

        when(userProfileRepository.existsById(53L)).thenReturn(true);

        assertThatThrownBy(() -> userService.createUser(1L, "OWNER", request))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void createUser_throwsOnDuplicateEmail() {
        CreateUserRequest request = new CreateUserRequest();
        request.setId(54L);
        request.setEmail("dup@example.com");
        request.setRole(Role.USER);

        when(userProfileRepository.existsById(54L)).thenReturn(false);
        when(userProfileRepository.existsByEmail("dup@example.com")).thenReturn(true);

        assertThatThrownBy(() -> userService.createUser(1L, "OWNER", request))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // --- updateUserByAdmin ---

    @Test
    void updateUserByAdmin_forbidsAdminEditingAnotherAdmin() {
        UserProfile admin = new UserProfile(2L, "admin@example.com", Role.ADMIN);
        UserProfile otherAdmin = new UserProfile(3L, "admin2@example.com", Role.ADMIN);
        UpdateProfileRequest request = new UpdateProfileRequest();
        request.setFirstName("НовоеИмя");

        when(userProfileRepository.findById(2L)).thenReturn(Optional.of(admin));
        when(userProfileRepository.findById(3L)).thenReturn(Optional.of(otherAdmin));

        assertThatThrownBy(() -> userService.updateUserByAdmin(2L, "ADMIN", 3L, request))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void updateUserByAdmin_allowsAdminEditingStaff() {
        UserProfile admin = new UserProfile(2L, "admin@example.com", Role.ADMIN);
        UserProfile staff = new UserProfile(4L, "staff@example.com", Role.STAFF);
        UpdateProfileRequest request = new UpdateProfileRequest();
        request.setFirstName("Сергей");

        when(userProfileRepository.findById(2L)).thenReturn(Optional.of(admin));
        when(userProfileRepository.findById(4L)).thenReturn(Optional.of(staff));
        when(userProfileRepository.save(any(UserProfile.class))).thenAnswer(inv -> inv.getArgument(0));

        UserDto result = userService.updateUserByAdmin(2L, "ADMIN", 4L, request);

        assertThat(result.getFirstName()).isEqualTo("Сергей");
    }

    // --- updateUserRole ---

    @Test
    void updateUserRole_throwsWhenNewRoleNull() {
        assertThatThrownBy(() -> userService.updateUserRole(1L, "OWNER", 10L, null))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(internalServiceClient);
    }

    @Test
    void updateUserRole_forbidsAssigningOwnerRole() {
        assertThatThrownBy(() -> userService.updateUserRole(1L, "OWNER", 10L, Role.OWNER))
                .isInstanceOf(ForbiddenException.class);
        verifyNoInteractions(internalServiceClient);
    }

    @Test
    void updateUserRole_forbidsChangingOwnersRole() {
        UserProfile owner = new UserProfile(1L, "owner@example.com", Role.OWNER);
        when(userProfileRepository.findById(1L)).thenReturn(Optional.of(owner));

        assertThatThrownBy(() -> userService.updateUserRole(1L, "OWNER", 1L, Role.ADMIN))
                .isInstanceOf(ForbiddenException.class);
        verifyNoInteractions(internalServiceClient);
    }

    @Test
    void updateUserRole_allowsOwnerToPromoteUserToAdminAndSyncsAuthService() {
        UserProfile target = new UserProfile(10L, "user@example.com", Role.USER);
        when(userProfileRepository.findById(10L)).thenReturn(Optional.of(target));
        when(userProfileRepository.save(any(UserProfile.class))).thenAnswer(inv -> inv.getArgument(0));

        UserDto result = userService.updateUserRole(1L, "OWNER", 10L, Role.ADMIN);

        assertThat(result.getRole()).isEqualTo(Role.ADMIN);
        InOrder order = inOrder(internalServiceClient, userProfileRepository);
        order.verify(internalServiceClient).updateAuthUserRole(10L, Role.ADMIN);
        order.verify(userProfileRepository).save(target);
    }

    @Test
    void updateUserRole_allowsAdminToChangeUserToStaff() {
        UserProfile admin = new UserProfile(2L, "admin@example.com", Role.ADMIN);
        UserProfile target = new UserProfile(10L, "user@example.com", Role.USER);
        when(userProfileRepository.findById(2L)).thenReturn(Optional.of(admin));
        when(userProfileRepository.findById(10L)).thenReturn(Optional.of(target));
        when(userProfileRepository.save(any(UserProfile.class))).thenAnswer(inv -> inv.getArgument(0));

        UserDto result = userService.updateUserRole(2L, "ADMIN", 10L, Role.STAFF);

        assertThat(result.getRole()).isEqualTo(Role.STAFF);
        verify(internalServiceClient).updateAuthUserRole(10L, Role.STAFF);
    }

    @Test
    void updateUserRole_forbidsAdminPromotingUserToAdmin() {
        UserProfile admin = new UserProfile(2L, "admin@example.com", Role.ADMIN);
        UserProfile target = new UserProfile(10L, "user@example.com", Role.USER);
        when(userProfileRepository.findById(2L)).thenReturn(Optional.of(admin));
        when(userProfileRepository.findById(10L)).thenReturn(Optional.of(target));

        assertThatThrownBy(() -> userService.updateUserRole(2L, "ADMIN", 10L, Role.ADMIN))
                .isInstanceOf(ForbiddenException.class);
        verifyNoInteractions(internalServiceClient);
        verify(userProfileRepository, never()).save(any());
    }

    @Test
    void updateUserRole_doesNotSaveLocallyIfAuthServiceFails() {
        UserProfile target = new UserProfile(10L, "user@example.com", Role.USER);
        when(userProfileRepository.findById(10L)).thenReturn(Optional.of(target));
        doThrow(new ExternalServiceException("auth unavailable"))
                .when(internalServiceClient).updateAuthUserRole(10L, Role.STAFF);

        assertThatThrownBy(() -> userService.updateUserRole(1L, "OWNER", 10L, Role.STAFF))
                .isInstanceOf(ExternalServiceException.class);
        verify(userProfileRepository, never()).save(any());
    }

    // --- deleteUser ---

    @Test
    void deleteUser_forbidsDeletingOwner() {
        UserProfile owner = new UserProfile(1L, "owner@example.com", Role.OWNER);
        when(userProfileRepository.findById(1L)).thenReturn(Optional.of(owner));

        assertThatThrownBy(() -> userService.deleteUser(1L, "OWNER", 1L))
                .isInstanceOf(ForbiddenException.class);
        verifyNoInteractions(internalServiceClient);
        verify(userProfileRepository, never()).delete(any());
    }

    @Test
    void deleteUser_allowsSelfDeletionAndCallsServicesInOrder() {
        UserProfile user = new UserProfile(10L, "user@example.com", Role.USER);
        when(userProfileRepository.findById(10L)).thenReturn(Optional.of(user));

        userService.deleteUser(10L, "USER", 10L);

        InOrder order = inOrder(internalServiceClient, userProfileRepository);
        order.verify(internalServiceClient).deleteOrderUserData(10L);
        order.verify(internalServiceClient).deleteAuthUser(10L);
        order.verify(userProfileRepository).delete(user);
    }

    @Test
    void deleteUser_forbidsRegularUserDeletingAnotherAccount() {
        UserProfile caller = new UserProfile(10L, "u1@example.com", Role.USER);
        UserProfile target = new UserProfile(11L, "u2@example.com", Role.USER);
        when(userProfileRepository.findById(10L)).thenReturn(Optional.of(caller));
        when(userProfileRepository.findById(11L)).thenReturn(Optional.of(target));

        assertThatThrownBy(() -> userService.deleteUser(10L, "USER", 11L))
                .isInstanceOf(ForbiddenException.class);
        verifyNoInteractions(internalServiceClient);
    }

    @Test
    void deleteUser_forbidsAdminDeletingAnotherAdmin() {
        UserProfile admin = new UserProfile(2L, "a1@example.com", Role.ADMIN);
        UserProfile otherAdmin = new UserProfile(3L, "a2@example.com", Role.ADMIN);
        when(userProfileRepository.findById(2L)).thenReturn(Optional.of(admin));
        when(userProfileRepository.findById(3L)).thenReturn(Optional.of(otherAdmin));

        assertThatThrownBy(() -> userService.deleteUser(2L, "ADMIN", 3L))
                .isInstanceOf(ForbiddenException.class);
        verifyNoInteractions(internalServiceClient);
    }

    @Test
    void deleteUser_allowsOwnerToDeleteAdmin() {
        UserProfile admin = new UserProfile(3L, "a2@example.com", Role.ADMIN);
        when(userProfileRepository.findById(3L)).thenReturn(Optional.of(admin));

        userService.deleteUser(1L, "OWNER", 3L);

        verify(internalServiceClient).deleteOrderUserData(3L);
        verify(internalServiceClient).deleteAuthUser(3L);
        verify(userProfileRepository).delete(admin);
    }

    @Test
    void deleteUser_abortsIfOrderServiceFails() {
        UserProfile user = new UserProfile(10L, "user@example.com", Role.USER);
        when(userProfileRepository.findById(10L)).thenReturn(Optional.of(user));
        doThrow(new ExternalServiceException("order down"))
                .when(internalServiceClient).deleteOrderUserData(10L);

        assertThatThrownBy(() -> userService.deleteUser(10L, "USER", 10L))
                .isInstanceOf(ExternalServiceException.class);
        verify(internalServiceClient, never()).deleteAuthUser(any());
        verify(userProfileRepository, never()).delete(any());
    }

    @Test
    void deleteUser_doesNotDeleteLocallyIfAuthServiceFails() {
        UserProfile user = new UserProfile(10L, "user@example.com", Role.USER);
        when(userProfileRepository.findById(10L)).thenReturn(Optional.of(user));
        doThrow(new ExternalServiceException("auth down"))
                .when(internalServiceClient).deleteAuthUser(10L);

        assertThatThrownBy(() -> userService.deleteUser(10L, "USER", 10L))
                .isInstanceOf(ExternalServiceException.class);
        verify(internalServiceClient).deleteOrderUserData(10L);
        verify(userProfileRepository, never()).delete(any());
    }
}