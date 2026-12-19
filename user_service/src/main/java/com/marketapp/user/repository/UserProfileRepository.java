package com.marketapp.user.repository;

import com.marketapp.user.entity.UserProfile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface UserProfileRepository extends JpaRepository<UserProfile, Long> {

    Optional<UserProfile> findByEmail(String email);

    boolean existsByEmail(String email);

    List<UserProfile> findByRole(UserProfile.Role role);

    List<UserProfile> findByRoleIn(Collection<UserProfile.Role> roles);
}
