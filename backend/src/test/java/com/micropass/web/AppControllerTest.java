package com.micropass.web;

import com.micropass.domain.App;
import com.micropass.domain.AppEnvironmentVariable;
import com.micropass.domain.AppEnvironmentVariableRepository;
import com.micropass.domain.AppRepository;
import com.micropass.domain.DeploymentRepository;
import com.micropass.domain.DeploymentOutboxRepository;
import com.micropass.service.DeploymentPipelineService;
import com.micropass.service.DockerService;
import com.micropass.service.GitService;
import com.micropass.service.LogStreamService;
import com.micropass.service.ProxyRoutingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AppControllerTest {

    private AppRepository appRepository;
    private AppEnvironmentVariableRepository envVarRepository;
    private DockerService dockerService;
    private AppController controller;

    @BeforeEach
    void setUp() {
        appRepository = mock(AppRepository.class);
        envVarRepository = mock(AppEnvironmentVariableRepository.class);
        dockerService = mock(DockerService.class);
        when(appRepository.save(any(App.class))).thenAnswer(invocation -> invocation.getArgument(0));
        controller = new AppController(
                appRepository,
                mock(DeploymentRepository.class),
                mock(DeploymentOutboxRepository.class),
                mock(DeploymentPipelineService.class),
                mock(LogStreamService.class),
                dockerService,
                mock(GitService.class),
                mock(ProxyRoutingService.class),
                envVarRepository);
    }

    @Test
    void createApp_rejectsDockerfileTraversal() {
        AppController.CreateAppRequest request = new AppController.CreateAppRequest(
                "demo", "https://example.test/demo.git", "main", "../Dockerfile", 8080);

        assertThatThrownBy(() -> controller.createApp(request))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("inside the repository root");
    }

    @Test
    void createApp_normalizesSafeRelativeDockerfilePath() {
        AppController.CreateAppRequest request = new AppController.CreateAppRequest(
                "Demo", "https://example.test/demo.git", "main", "docker/../Dockerfile", 8080);

        controller.createApp(request);

        ArgumentCaptor<App> captor = ArgumentCaptor.forClass(App.class);
        org.mockito.Mockito.verify(appRepository).save(captor.capture());
        assertThat(captor.getValue().getName()).isEqualTo("demo");
        assertThat(captor.getValue().getDockerfilePath()).isEqualTo("Dockerfile");
    }

    @Test
    void getAppEnvironmentVariables_masksSecretValues() {
        App app = new App(1L, "demo", "https://example.test", "main", "Dockerfile", 80, 9100, "cid-1", null);
        when(appRepository.existsById(1L)).thenReturn(true);
        AppEnvironmentVariable ordinary = new AppEnvironmentVariable(app, "PORT", "8080", false);
        AppEnvironmentVariable secret = new AppEnvironmentVariable(app, "DB_PASS", "super-secret-pw", true);
        when(envVarRepository.findByAppIdOrderByKeyAsc(1L)).thenReturn(java.util.List.of(ordinary, secret));

        var response = controller.getAppEnvironmentVariables(1L);

        assertThat(response.getStatusCode().is2xxSuccessful()).isTrue();
        assertThat(response.getBody()).hasSize(2);
        assertThat(response.getBody().get(0).value()).isEqualTo("8080");
        assertThat(response.getBody().get(1).value()).isEqualTo("••••••••");
        assertThat(response.getBody().get(1).isSecret()).isTrue();
    }

    @Test
    void getRuntimeLogs_returnsContainerLogsWhenRunning() {
        App app = new App(1L, "demo", "https://example.test", "main", "Dockerfile", 80, 9100, "cid-123", null);
        when(appRepository.findById(1L)).thenReturn(java.util.Optional.of(app));
        when(dockerService.isContainerRunning("cid-123")).thenReturn(true);
        when(dockerService.getContainerLogs("cid-123", 50)).thenReturn("Server started on port 80");

        var response = controller.getRuntimeLogs(1L, 50);

        assertThat(response.getStatusCode().is2xxSuccessful()).isTrue();
        assertThat(response.getBody().running()).isTrue();
        assertThat(response.getBody().containerId()).isEqualTo("cid-123");
        assertThat(response.getBody().logs()).contains("Server started on port 80");
    }
}
