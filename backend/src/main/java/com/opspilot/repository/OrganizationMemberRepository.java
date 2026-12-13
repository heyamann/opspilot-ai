package com.opspilot.repository;

import com.opspilot.domain.OrganizationMember;
import com.opspilot.domain.enums.MembershipStatus;
import com.opspilot.domain.enums.Role;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface OrganizationMemberRepository extends JpaRepository<OrganizationMember, Long> {

    List<OrganizationMember> findByOrganization_IdOrderByUser_FullNameAsc(Long organizationId);

    Optional<OrganizationMember> findByOrganization_IdAndUser_Id(Long organizationId, Long userId);

    boolean existsByOrganization_IdAndUser_Id(Long organizationId, Long userId);

    long countByOrganization_IdAndRoleAndStatus(Long organizationId, Role role, MembershipStatus status);
}
