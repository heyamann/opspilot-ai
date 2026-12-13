package com.opspilot.repository;

import com.opspilot.domain.User;
import com.opspilot.domain.enums.Role;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {

    @Query("select u.organization.id from User u where u.id = :userId")
    Optional<Long> findOrganizationIdById(@Param("userId") Long userId);

    Optional<User> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    List<User> findAllByOrderByFullNameAsc();

    List<User> findByRoleAndActiveTrueOrderByFullNameAsc(Role role);

    long countByRoleAndActiveTrue(Role role);
}
