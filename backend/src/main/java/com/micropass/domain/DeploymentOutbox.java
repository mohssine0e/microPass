package com.micropass.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

@Entity
@Table(name = "deployment_outbox")
public class DeploymentOutbox {
    @Id
    @Column(name = "deployment_id")
    private Long deploymentId;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    private LocalDateTime processedAt;

    @Column(nullable = false)
    private int attempts;

    @Column(length = 500)
    private String lastError;

    protected DeploymentOutbox() {}

    public DeploymentOutbox(Long deploymentId) {
        this.deploymentId = deploymentId;
        this.createdAt = LocalDateTime.now();
    }

    public Long getDeploymentId() { return deploymentId; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getProcessedAt() { return processedAt; }
    public int getAttempts() { return attempts; }
    public String getLastError() { return lastError; }

    public void markProcessed() {
        processedAt = LocalDateTime.now();
        lastError = null;
        attempts++;
    }

    public void recordFailure(String message) {
        attempts++;
        lastError = message == null ? "Publisher failed" : message.substring(0, Math.min(500, message.length()));
    }
}
