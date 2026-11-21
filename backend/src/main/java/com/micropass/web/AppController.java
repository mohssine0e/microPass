package com.micropass.web;

import com.micropass.domain.App;
import com.micropass.domain.AppEnvironmentVariable;
import com.micropass.domain.AppEnvironmentVariableRepository;
import com.micropass.domain.AppRepository;
import com.micropass.domain.Deployment;
import com.micropass.domain.DeploymentRepository;
import com.micropass.domain.DeploymentOutbox;
import com.micropass.domain.DeploymentOutboxRepository;
import com.micropass.domain.DeploymentStatus;
import com.micropass.service.DeploymentPipelineService;
import com.micropass.service.DockerService;
import com.micropass.service.LogStreamService;
import com.micropass.service.ProxyRoutingService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Map;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;

@RestController
@RequestMapping("/api")
public class AppController {

    private final AppRepository appRepository;
    private final DeploymentRepository deploymentRepository;
    private final DeploymentOutboxRepository outboxRepository;
    private final DeploymentPipelineService pipelineService;
    private final LogStreamService logStreamService;
    private final DockerService dockerService;
    private final com.micropass.service.GitService gitService;
    private final ProxyRoutingService proxyRoutingService;
    private final AppEnvironmentVariableRepository envVarRepository;

    public AppController(
            AppRepository appRepository,
            DeploymentRepository deploymentRepository,
            DeploymentOutboxRepository outboxRepository,
            DeploymentPipelineService pipelineService,
            LogStreamService logStreamService,
            DockerService dockerService,
            com.micropass.service.GitService gitService,
            ProxyRoutingService proxyRoutingService) {
        this(appRepository, deploymentRepository, outboxRepository, pipelineService,
                logStreamService, dockerService, gitService, proxyRoutingService, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public AppController(
            AppRepository appRepository,
            DeploymentRepository deploymentRepository,
            DeploymentOutboxRepository outboxRepository,
            DeploymentPipelineService pipelineService,
            LogStreamService logStreamService,
            DockerService dockerService,
            com.micropass.service.GitService gitService,
            ProxyRoutingService proxyRoutingService,
            AppEnvironmentVariableRepository envVarRepository) {
        this.appRepository = appRepository;
        this.deploymentRepository = deploymentRepository;
        this.outboxRepository = outboxRepository;
        this.pipelineService = pipelineService;
        this.logStreamService = logStreamService;
        this.dockerService = dockerService;
        this.gitService = gitService;
        this.proxyRoutingService = proxyRoutingService;
        this.envVarRepository = envVarRepository;
    }

    public record CreateAppRequest(
            @NotBlank
            @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9_-]{0,62}",
                    message = "must start with a letter or number and contain only letters, numbers, '-' or '_'")
            String name,
            @NotBlank @Size(max = 2048) String gitUrl,
            @Size(max = 255) String defaultBranch,
            @Size(max = 500) String dockerfilePath,
            @Min(1) @Max(65535) Integer targetPort
    ) {}

    @PostMapping("/apps")
    public ResponseEntity<App> createApp(@RequestBody @Valid CreateAppRequest req) {
        String dockerfilePath = normalizeDockerfilePath(req.dockerfilePath());
        App app = App.builder()
                .name(req.name().trim().toLowerCase())
                .gitUrl(req.gitUrl().trim())
                .defaultBranch(req.defaultBranch() == null || req.defaultBranch().isBlank() ? "main" : req.defaultBranch().trim())
                .dockerfilePath(dockerfilePath)
                .targetPort(req.targetPort() != null ? req.targetPort() : 80)
                .build();
        return ResponseEntity.ok(appRepository.save(app));
    }

    @GetMapping("/git/branches")
    public ResponseEntity<List<String>> getBranches(@RequestParam String gitUrl) {
        return ResponseEntity.ok(gitService.listRemoteBranches(gitUrl));
    }

    @GetMapping("/apps/{id}/latest-deployment")
    public ResponseEntity<DeploymentResponse> getLatestDeployment(@PathVariable Long id) {
        return deploymentRepository.findTopByAppIdOrderByIdDesc(id)
                .map(d -> ResponseEntity.ok(toResponse(d)))
                .orElse(ResponseEntity.noContent().build());
    }

    @GetMapping("/apps/{id}/deployments")
    public ResponseEntity<List<DeploymentResponse>> getDeploymentHistory(@PathVariable Long id) {
        if (!appRepository.existsById(id)) {
            return ResponseEntity.notFound().build();
        }
        List<DeploymentResponse> history = deploymentRepository.findByAppIdOrderByIdDesc(id)
                .stream()
                .map(this::toResponse)
                .toList();
        return ResponseEntity.ok(history);
    }

    @GetMapping("/apps")
    public ResponseEntity<List<App>> listApps() {
        return ResponseEntity.ok(appRepository.findAll());
    }

    @PostMapping("/apps/{id}/deploy")
    public ResponseEntity<DeploymentResponse> triggerDeploy(@PathVariable Long id) {
        Deployment deployment = pipelineService.triggerDeployment(id);
        return ResponseEntity.accepted().body(toResponse(deployment));
    }

    @PostMapping("/apps/{id}/stop")
    public ResponseEntity<Map<String, String>> stopApp(@PathVariable Long id) {
        pipelineService.stopApp(id);
        return ResponseEntity.ok(Map.of("message", "Application stopped successfully"));
    }

    @DeleteMapping("/apps/{id}")
    public ResponseEntity<Map<String, String>> deleteApp(@PathVariable Long id) {
        pipelineService.deleteApp(id);
        return ResponseEntity.ok(Map.of("message", "Application and workspace deleted successfully"));
    }

    @PostMapping("/deployments/{id}/cancel")
    public ResponseEntity<Map<String, Object>> cancelDeployment(@PathVariable Long id) {
        boolean cancelled = pipelineService.cancelDeployment(id);
        return ResponseEntity.ok(Map.of(
                "deploymentId", id,
                "cancelled", cancelled,
                "message", cancelled ? "Cancellation signal sent" : "Deployment is not currently active"
        ));
    }

    @GetMapping("/apps/{id}/status")
    public ResponseEntity<Map<String, Object>> getAppStatus(@PathVariable Long id) {
        return appRepository.findById(id).map(app -> {
            String containerNameOrId = app.getActiveContainerId() != null && !app.getActiveContainerId().isBlank()
                    ? app.getActiveContainerId()
                    : "micropass-" + app.getName();
            boolean isRunning = dockerService.isContainerRunning(containerNameOrId);
            String stableUrl = isRunning ? proxyRoutingService.urlFor(app) : null;
            return ResponseEntity.ok(Map.<String, Object>of(
                    "appId", app.getId(),
                    "name", app.getName(),
                    "running", isRunning,
                    "allocatedPort", app.getAllocatedPort() != null ? app.getAllocatedPort() : 0,
                    "activeContainerId", app.getActiveContainerId() != null ? app.getActiveContainerId() : "",
                    "stableUrl", stableUrl != null ? stableUrl : ""
            ));
        }).orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/deployments/{id}")
    public ResponseEntity<DeploymentResponse> getDeployment(@PathVariable Long id) {
        return deploymentRepository.findById(id)
                .map(d -> ResponseEntity.ok(toResponse(d)))
                .orElse(ResponseEntity.notFound().build());
    }

    private DeploymentResponse toResponse(Deployment d) {
        return new DeploymentResponse(
                d.getId(),
                d.getApp() != null ? d.getApp().getId() : null,
                d.getApp() != null ? d.getApp().getName() : null,
                d.getStatus(),
                d.getCommitHash(),
                d.getImageTag(),
                d.getContainerId(),
                d.getPort(),
                d.getStartedAt(),
                d.getFinishedAt(),
                queueState(d),
                d.getRecoveryMessage()
        );
    }

    private String queueState(Deployment deployment) {
        if (deployment.getStatus() != DeploymentStatus.QUEUED) return null;
        return outboxRepository.findById(deployment.getId())
                .map(this::outboxState)
                .orElse("PENDING");
    }

    private String outboxState(DeploymentOutbox outbox) {
        if (outbox.getProcessedAt() != null) return "BROKER_ACCEPTED";
        if (outbox.getLastError() != null) return "RETRYING";
        return "PENDING";
    }

    private String normalizeDockerfilePath(String requestedPath) {
        String value = requestedPath == null || requestedPath.isBlank()
                ? "Dockerfile"
                : requestedPath.trim();
        if (value.matches("^[A-Za-z]:[\\\\/].*") || value.startsWith("/") || value.startsWith("\\\\")) {
            throw new InvalidRequestException("dockerfilePath must be relative to the repository root");
        }
        try {
            Path normalized = Path.of(value).normalize();
            if (normalized.toString().isBlank() || normalized.startsWith("..")) {
                throw new InvalidRequestException("dockerfilePath must stay inside the repository root");
            }
            return normalized.toString().replace('\\', '/');
        } catch (InvalidPathException exception) {
            throw new InvalidRequestException("dockerfilePath is not a valid path");
        }
    }

    @GetMapping(value = "/deployments/{id}/logs/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamLogs(@PathVariable Long id) {
        Deployment deployment = deploymentRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Deployment not found: " + id));

        boolean isTerminal = deployment.getFinishedAt() != null ||
                deployment.getStatus() == com.micropass.domain.DeploymentStatus.HEALTHY ||
                deployment.getStatus() == com.micropass.domain.DeploymentStatus.FAILED ||
                deployment.getStatus() == com.micropass.domain.DeploymentStatus.CANCELLED ||
                deployment.getStatus() == com.micropass.domain.DeploymentStatus.STOPPED;

        return logStreamService.subscribe(id, deployment.getBuildLogs(), isTerminal);
    }

    public static final String SECRET_MASK = "••••••••";

    public record EnvironmentVariableDto(
            Long id,
            @NotBlank String key,
            String value,
            boolean isSecret,
            java.time.LocalDateTime updatedAt
    ) {}

    public record SaveEnvironmentVariablesRequest(
            List<EnvironmentVariableDto> variables
    ) {}

    public record RuntimeLogsResponse(
            String containerId,
            boolean running,
            String logs
    ) {}

    @GetMapping("/apps/{id}/env")
    public ResponseEntity<List<EnvironmentVariableDto>> getAppEnvironmentVariables(@PathVariable Long id) {
        if (!appRepository.existsById(id)) {
            return ResponseEntity.notFound().build();
        }
        List<EnvironmentVariableDto> list = envVarRepository.findByAppIdOrderByKeyAsc(id).stream()
                .map(v -> new EnvironmentVariableDto(
                        v.getId(),
                        v.getKey(),
                        v.isSecret() ? SECRET_MASK : v.getValue(),
                        v.isSecret(),
                        v.getUpdatedAt()
                ))
                .toList();
        return ResponseEntity.ok(list);
    }

    @PutMapping("/apps/{id}/env")
    @org.springframework.transaction.annotation.Transactional
    public ResponseEntity<List<EnvironmentVariableDto>> saveAppEnvironmentVariables(
            @PathVariable Long id,
            @RequestBody @Valid SaveEnvironmentVariablesRequest request) {
        App app = appRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("App not found: " + id));

        List<EnvironmentVariableDto> incoming = request.variables() != null ? request.variables() : List.of();
        java.util.Set<String> incomingKeys = new java.util.HashSet<>();

        for (EnvironmentVariableDto dto : incoming) {
            String key = dto.key().trim();
            if (key.isBlank()) continue;
            incomingKeys.add(key);

            var existing = envVarRepository.findByAppIdAndKey(id, key);
            if (existing.isPresent()) {
                AppEnvironmentVariable var = existing.get();
                if (!(var.isSecret() && SECRET_MASK.equals(dto.value()))) {
                    var.setValue(dto.value() != null ? dto.value() : "");
                }
                var.setSecret(dto.isSecret());
                envVarRepository.save(var);
            } else {
                String val = (dto.isSecret() && SECRET_MASK.equals(dto.value())) ? "" : (dto.value() != null ? dto.value() : "");
                AppEnvironmentVariable var = new AppEnvironmentVariable(app, key, val, dto.isSecret());
                envVarRepository.save(var);
            }
        }

        List<AppEnvironmentVariable> current = envVarRepository.findByAppIdOrderByKeyAsc(id);
        for (AppEnvironmentVariable v : current) {
            if (!incomingKeys.contains(v.getKey())) {
                envVarRepository.delete(v);
            }
        }

        return getAppEnvironmentVariables(id);
    }

    @DeleteMapping("/apps/{id}/env/{key}")
    @org.springframework.transaction.annotation.Transactional
    public ResponseEntity<Void> deleteAppEnvironmentVariable(@PathVariable Long id, @PathVariable String key) {
        envVarRepository.deleteByAppIdAndKey(id, key);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/apps/{id}/runtime-logs")
    public ResponseEntity<RuntimeLogsResponse> getRuntimeLogs(
            @PathVariable Long id,
            @RequestParam(defaultValue = "200") int tail) {
        App app = appRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("App not found: " + id));

        String containerId = app.getActiveContainerId();
        if (containerId == null || containerId.isBlank()) {
            return ResponseEntity.ok(new RuntimeLogsResponse(null, false, "No active container running for this application."));
        }

        boolean running = dockerService.isContainerRunning(containerId);
        String logs = dockerService.getContainerLogs(containerId, tail);
        return ResponseEntity.ok(new RuntimeLogsResponse(containerId, running, logs));
    }
}
