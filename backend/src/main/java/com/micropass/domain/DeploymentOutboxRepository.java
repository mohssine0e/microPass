package com.micropass.domain;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface DeploymentOutboxRepository extends JpaRepository<DeploymentOutbox, Long> {
    List<DeploymentOutbox> findByProcessedAtIsNullOrderByDeploymentIdAsc(Pageable pageable);
}
