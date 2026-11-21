package com.micropass.domain;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface AppEnvironmentVariableRepository extends JpaRepository<AppEnvironmentVariable, Long> {

    List<AppEnvironmentVariable> findByAppIdOrderByKeyAsc(Long appId);

    Optional<AppEnvironmentVariable> findByAppIdAndKey(Long appId, String key);

    void deleteByAppIdAndKey(Long appId, String key);
}
