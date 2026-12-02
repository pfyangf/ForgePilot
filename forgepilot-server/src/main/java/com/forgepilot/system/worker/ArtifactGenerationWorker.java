package com.forgepilot.system.worker;

import com.forgepilot.project.artifact.ArtifactFlowService;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "forgepilot.workers.artifact-generation.enabled", havingValue = "true", matchIfMissing = true)
public class ArtifactGenerationWorker {

    private static final Logger log = LoggerFactory.getLogger(ArtifactGenerationWorker.class);
    private final ArtifactFlowService artifactFlowService;
    private final long staleMs;

    public ArtifactGenerationWorker(
            ArtifactFlowService artifactFlowService,
            @Value("${forgepilot.workers.artifact-generation.stale-ms:900000}") long staleMs) {
        this.artifactFlowService = artifactFlowService;
        this.staleMs = staleMs;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void recoverInterrupted() {
        int n = artifactFlowService.failInterruptedRunningJobs();
        if (n > 0) {
            log.warn("startup marked {} interrupted artifact generation jobs as failed", n);
        }
    }

    @Scheduled(fixedDelayString = "${forgepilot.workers.artifact-generation.delay-ms:2000}")
    public void tick() {
        int stale = artifactFlowService.failStaleRunningJobs(Duration.ofMillis(Math.max(staleMs, 1)));
        int processed = artifactFlowService.processPendingJobs();
        if (stale > 0 || processed > 0) {
            log.debug("artifact generation worker stale={} processed={}", stale, processed);
        }
    }
}
