package com.opspilot.repository;

import com.opspilot.domain.IngestionCredential;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface IngestionCredentialRepository extends JpaRepository<IngestionCredential, Long> {

    List<IngestionCredential> findByService_IdOrderByCreatedAtDesc(Long serviceId);

    List<IngestionCredential> findByTokenPrefixAndRevokedAtIsNull(String tokenPrefix);

    Optional<IngestionCredential> findByIdAndOrganization_Id(Long id, Long organizationId);

    List<IngestionCredential> findByOrganization_IdOrderByCreatedAtDesc(Long organizationId);
}
