package com.opspilot.repository;

import com.opspilot.domain.OrganizationInvitation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface OrganizationInvitationRepository extends JpaRepository<OrganizationInvitation, Long> {

    Optional<OrganizationInvitation> findByTokenHash(String tokenHash);

    List<OrganizationInvitation> findByOrganization_IdOrderByCreatedAtDesc(Long organizationId);

    Optional<OrganizationInvitation> findByIdAndOrganization_Id(Long id, Long organizationId);

    boolean existsByOrganization_IdAndEmailIgnoreCaseAndAcceptedAtIsNullAndRevokedAtIsNull(
            Long organizationId, String email);
}
