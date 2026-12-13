package com.opspilot.repository;

import com.opspilot.domain.MetricSample;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;

public interface MetricSampleRepository extends JpaRepository<MetricSample, Long> {

    List<MetricSample> findTop12ByOrganization_IdOrderByOccurredAtDesc(Long organizationId);

    List<MetricSample> findByService_IdAndMetricNameAndOccurredAtAfterOrderByOccurredAtDesc(
            Long serviceId, String metricName, Instant after);

    List<MetricSample> findByService_IdAndOccurredAtAfterOrderByOccurredAtAsc(Long serviceId, Instant after);

    long countByOrganization_IdAndOccurredAtAfter(Long organizationId, Instant after);

    long countByService_IdAndOccurredAtAfter(Long serviceId, Instant after);
}
