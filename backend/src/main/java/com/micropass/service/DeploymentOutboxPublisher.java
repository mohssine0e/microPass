package com.micropass.service;

import com.micropass.config.RabbitConfig;
import com.micropass.domain.Deployment;
import com.micropass.domain.DeploymentOutbox;
import com.micropass.domain.DeploymentOutboxRepository;
import com.micropass.domain.DeploymentRepository;
import com.micropass.domain.DeploymentStatus;
import com.micropass.service.event.DeploymentTriggerEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

@Service
public class DeploymentOutboxPublisher {
    private static final Logger log = LoggerFactory.getLogger(DeploymentOutboxPublisher.class);

    private final DeploymentOutboxRepository outboxRepository;
    private final DeploymentRepository deploymentRepository;
    private final RabbitTemplate rabbitTemplate;
    private volatile boolean recoveryComplete;

    public DeploymentOutboxPublisher(DeploymentOutboxRepository outboxRepository,
                                     DeploymentRepository deploymentRepository,
                                     RabbitTemplate rabbitTemplate) {
        this.outboxRepository = outboxRepository;
        this.deploymentRepository = deploymentRepository;
        this.rabbitTemplate = rabbitTemplate;
    }

    @Scheduled(initialDelayString = "${micropass.outbox.dispatch-ms:2000}",
               fixedDelayString = "${micropass.outbox.dispatch-ms:2000}")
    public synchronized void publishPending() {
        if (!recoveryComplete) return;
        List<DeploymentOutbox> pending = outboxRepository.findByProcessedAtIsNullOrderByDeploymentIdAsc(
                PageRequest.of(0, 25));
        for (DeploymentOutbox entry : pending) {
            Optional<Deployment> deployment = deploymentRepository.findById(entry.getDeploymentId());
            if (deployment.isEmpty() || deployment.get().getStatus() != DeploymentStatus.QUEUED) {
                // Cancellation, deletion, or an earlier delivery won the race.
                entry.markProcessed();
                outboxRepository.save(entry);
                continue;
            }

            Deployment d = deployment.get();
            CorrelationData correlation = new CorrelationData(String.valueOf(d.getId()));
            try {
                rabbitTemplate.convertAndSend(RabbitConfig.DEPLOYMENT_EXCHANGE,
                        RabbitConfig.DEPLOYMENT_ROUTING_KEY,
                        new DeploymentTriggerEvent(d.getId(), d.getApp().getId(), d.getApp().getName()),
                        correlation);
                CorrelationData.Confirm confirm = correlation.getFuture().get(5, TimeUnit.SECONDS);
                if (!confirm.isAck() || correlation.getReturned() != null) {
                    throw new IllegalStateException(confirm.isAck()
                            ? "RabbitMQ returned the unroutable message"
                            : "RabbitMQ rejected publication: " + confirm.getReason());
                }
                entry.markProcessed();
                outboxRepository.save(entry);
                log.info("RabbitMQ confirmed deployment #{}", d.getId());
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                recordFailure(entry, interrupted);
                return;
            } catch (Exception failure) {
                recordFailure(entry, failure);
                // The broker may be down. Retry on the next tick without flooding it.
                return;
            }
        }
    }

    public void resumeAfterRecovery() {
        recoveryComplete = true;
    }

    private void recordFailure(DeploymentOutbox entry, Exception failure) {
        entry.recordFailure(failure.getMessage());
        outboxRepository.save(entry);
        log.warn("Deployment #{} is still queued; RabbitMQ publication will retry: {}",
                entry.getDeploymentId(), failure.getMessage());
    }
}
