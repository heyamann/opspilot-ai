package com.opspilot.repository;

import com.opspilot.domain.ServiceDependency;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface ServiceDependencyRepository extends JpaRepository<ServiceDependency, Long> {

    List<ServiceDependency> findByService_IdOrderByDependsOnService_NameAsc(Long serviceId);

    List<ServiceDependency> findByService_IdIn(Collection<Long> serviceIds);

    void deleteByService_Id(Long serviceId);

    boolean existsByService_IdAndDependsOnService_Id(Long serviceId, Long dependsOnServiceId);
}
