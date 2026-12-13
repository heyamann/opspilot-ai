package com.opspilot.service;

import com.opspilot.api.dto.ServiceDtos;
import com.opspilot.api.error.ApiException;
import com.opspilot.domain.IngestionCredential;
import com.opspilot.domain.MonitoredService;
import com.opspilot.domain.Organization;
import com.opspilot.domain.enums.AuditOutcome;
import com.opspilot.repository.IngestionCredentialRepository;
import com.opspilot.security.SecurityUser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

@Service
public class ServiceCredentialService {

    private static final Logger log = LoggerFactory.getLogger(ServiceCredentialService.class);
    private static final String TOKEN_PREFIX = "ops_";
    private static final int PREFIX_LENGTH = 12;

    private final IngestionCredentialRepository credentialRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;
    private final SecureRandom secureRandom = new SecureRandom();

    public ServiceCredentialService(
            IngestionCredentialRepository credentialRepository,
            PasswordEncoder passwordEncoder,
            AuditService auditService) {
        this.credentialRepository = credentialRepository;
        this.passwordEncoder = passwordEncoder;
        this.auditService = auditService;
    }

    @Transactional
    public ServiceDtos.CredentialCreated create(
            MonitoredService service, String name, SecurityUser actor, String ipAddress) {
        Organization organization = service.getOrganization();
        String token = generateToken();
        String prefix = token.substring(0, PREFIX_LENGTH);

        IngestionCredential credential = new IngestionCredential();
        credential.setOrganization(organization);
        credential.setService(service);
        credential.setName(name == null || name.isBlank() ? "Default ingestion key" : name.trim());
        credential.setTokenPrefix(prefix);
        credential.setSecretHash(passwordEncoder.encode(token));
        IngestionCredential saved = credentialRepository.save(credential);

        auditService.record(actor.id(), actor.email(), "INGESTION_CREDENTIAL_CREATED", "SERVICE",
                String.valueOf(service.getId()), AuditOutcome.SUCCESS,
                "Credential " + saved.getId() + " (" + saved.getTokenPrefix() + "…) for " + service.getName(), ipAddress);

        return new ServiceDtos.CredentialCreated(
                saved.getId(),
                saved.getName(),
                saved.getTokenPrefix(),
                token,
                saved.getCreatedAt(),
                "Store this key now. Only a BCrypt hash is retained and the raw value cannot be shown again.");
    }

    @Transactional(readOnly = true)
    public List<ServiceDtos.CredentialView> list(MonitoredService service) {
        return credentialRepository.findByService_IdOrderByCreatedAtDesc(service.getId()).stream()
                .map(this::view)
                .toList();
    }

    @Transactional
    public ServiceDtos.CredentialView revoke(
            MonitoredService service, Long credentialId, SecurityUser actor, String ipAddress) {
        IngestionCredential credential = credentialRepository
                .findByIdAndOrganization_Id(credentialId, service.getOrganizationId())
                .filter(candidate -> candidate.getService().getId().equals(service.getId()))
                .orElseThrow(() -> ApiException.notFound("CREDENTIAL_NOT_FOUND",
                        "Credential " + credentialId + " was not found for this service"));
        if (credential.getRevokedAt() == null) {
            credential.setRevokedAt(Instant.now());
            credentialRepository.save(credential);
            auditService.record(actor.id(), actor.email(), "INGESTION_CREDENTIAL_REVOKED", "SERVICE",
                    String.valueOf(service.getId()), AuditOutcome.SUCCESS,
                    "Credential " + credential.getId() + " (" + credential.getTokenPrefix() + "…)", ipAddress);
        }
        return view(credential);
    }

    public long activeCredentialCount(MonitoredService service) {
        return credentialRepository.findByService_IdOrderByCreatedAtDesc(service.getId()).stream()
                .filter(IngestionCredential::isActive)
                .count();
    }

    /**
     * Verifies an ingestion token. A cleartext prefix narrows candidates; the token
     * itself is compared against the BCrypt hash and never stored in clear text.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public AuthenticatedService authenticate(String rawToken) {
        if (rawToken == null || !rawToken.startsWith(TOKEN_PREFIX) || rawToken.length() < PREFIX_LENGTH + 8) {
            return null;
        }
        String prefix = rawToken.substring(0, PREFIX_LENGTH);
        List<IngestionCredential> candidates = credentialRepository.findByTokenPrefixAndRevokedAtIsNull(prefix);
        for (IngestionCredential candidate : candidates) {
            if (!passwordEncoder.matches(rawToken, candidate.getSecretHash())) {
                continue;
            }
            MonitoredService service = candidate.getService();
            if (service.isArchived() || !service.isIngestionEnabled()) {
                markError(service, "INGESTION_DISABLED: ingestion is disabled for this service");
                return null;
            }
            candidate.setLastUsedAt(Instant.now());
            credentialRepository.save(candidate);
            return new AuthenticatedService(
                    candidate.getId(),
                    candidate.getOrganization().getId(),
                    service.getId(),
                    service.getName());
        }
        return null;
    }

    /** Best-effort attribution of a rejected token so the integration screen can show it. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordAuthenticationFailure(String rawToken) {
        if (rawToken == null || rawToken.length() < PREFIX_LENGTH) {
            return;
        }
        String prefix = rawToken.substring(0, PREFIX_LENGTH);
        credentialRepository.findByTokenPrefixAndRevokedAtIsNull(prefix).stream().findFirst()
                .ifPresent(credential -> markError(credential.getService(),
                        "AUTH_FAILED: the credential is invalid or revoked"));
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markError(MonitoredService service, String message) {
        try {
            service.setLastIngestionError(message);
            service.setLastIngestionErrorAt(Instant.now());
            credentialRepository.flush();
            log.debug("Recorded ingestion error for service {}: {}", service.getId(), message);
        } catch (RuntimeException exception) {
            log.warn("Could not record ingestion error for service {}", service.getId(), exception);
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void clearError(Long serviceId, MonitoredService service) {
        if (service.getLastIngestionError() == null) {
            return;
        }
        service.setLastIngestionError(null);
        service.setLastIngestionErrorAt(null);
    }

    public static String fingerprint(String... parts) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (String part : parts) {
                digest.update((part == null ? "" : part).getBytes(StandardCharsets.UTF_8));
                digest.update((byte) '|');
            }
            return HexFormat.of().formatHex(digest.digest()).substring(0, 32);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    private ServiceDtos.CredentialView view(IngestionCredential credential) {
        return new ServiceDtos.CredentialView(
                credential.getId(),
                credential.getName(),
                credential.getTokenPrefix(),
                credential.getCreatedAt(),
                credential.getLastUsedAt(),
                credential.getRevokedAt(),
                credential.isActive());
    }

    private String generateToken() {
        byte[] bytes = new byte[24];
        secureRandom.nextBytes(bytes);
        return TOKEN_PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public record AuthenticatedService(Long credentialId, Long organizationId, Long serviceId, String serviceName) {
    }

    public Optional<IngestionCredential> findActive(Long credentialId) {
        return credentialRepository.findById(credentialId).filter(IngestionCredential::isActive);
    }
}
