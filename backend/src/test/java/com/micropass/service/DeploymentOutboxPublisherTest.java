package com.micropass.service;

import com.micropass.domain.App;
import com.micropass.domain.Deployment;
import com.micropass.domain.DeploymentOutbox;
import com.micropass.domain.DeploymentOutboxRepository;
import com.micropass.domain.DeploymentRepository;
import com.micropass.domain.DeploymentStatus;
import com.micropass.service.event.DeploymentTriggerEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DeploymentOutboxPublisherTest {
    private DeploymentOutboxRepository outboxRepository;
    private DeploymentRepository deploymentRepository;
    private RabbitTemplate rabbitTemplate;
    private DeploymentOutboxPublisher publisher;
    private DeploymentOutbox event;
    private Deployment deployment;

    @BeforeEach
    void setUp() {
        outboxRepository = mock(DeploymentOutboxRepository.class);
        deploymentRepository = mock(DeploymentRepository.class);
        rabbitTemplate = mock(RabbitTemplate.class);
        publisher = new DeploymentOutboxPublisher(outboxRepository, deploymentRepository, rabbitTemplate);
        publisher.resumeAfterRecovery();
        event = new DeploymentOutbox(21L);
        App app = App.builder().id(7L).name("demo").build();
        deployment = Deployment.builder().id(21L).app(app).status(DeploymentStatus.QUEUED).build();
        when(outboxRepository.findByProcessedAtIsNullOrderByDeploymentIdAsc(any(Pageable.class)))
                .thenReturn(List.of(event));
        when(deploymentRepository.findById(21L)).thenReturn(Optional.of(deployment));
    }

    @Test
    void confirmedPublicationMarksOutboxProcessed() {
        doAnswer(invocation -> {
            CorrelationData correlation = invocation.getArgument(3);
            correlation.getFuture().complete(new CorrelationData.Confirm(true, null));
            return null;
        }).when(rabbitTemplate).convertAndSend(any(String.class), any(String.class), any(DeploymentTriggerEvent.class), any(CorrelationData.class));

        publisher.publishPending();

        assertThat(event.getProcessedAt()).isNotNull();
        assertThat(event.getAttempts()).isEqualTo(1);
        verify(outboxRepository).save(event);
    }

    @Test
    void failedPublicationStaysPendingForRetry() {
        doAnswer(invocation -> { throw new IllegalStateException("broker offline"); })
                .when(rabbitTemplate).convertAndSend(any(String.class), any(String.class), any(DeploymentTriggerEvent.class), any(CorrelationData.class));

        publisher.publishPending();

        assertThat(event.getProcessedAt()).isNull();
        assertThat(event.getLastError()).contains("broker offline");
        verify(outboxRepository).save(event);
    }

    @Test
    void cancelledRequestIsNeverPublished() {
        deployment.setStatus(DeploymentStatus.CANCELLED);

        publisher.publishPending();

        assertThat(event.getProcessedAt()).isNotNull();
        verify(rabbitTemplate, never()).convertAndSend(any(String.class), any(String.class), any(DeploymentTriggerEvent.class), any(CorrelationData.class));
    }
}
