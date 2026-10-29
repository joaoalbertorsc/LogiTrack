package com.logitrack.user.repository;

import java.util.Optional;
import java.util.UUID;

import com.logitrack.user.entity.Role;
import com.logitrack.user.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<User, UUID> {

    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);

    boolean existsByRole(Role role);
}
