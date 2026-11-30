package com.forgepilot.project.web;

import jakarta.validation.constraints.Size;
import java.util.List;

public record UpdateSceneRequest(
        @Size(max = 64) String name,
        Boolean enabled,
        String defaultRepositoryId,
        @Size(max = 128) String branchNameRule,
        @Size(max = 128) String releaseTargetBranch,
        String defaultAgentProfileId,
        String defaultModelProviderId,
        @Size(max = 128) String defaultModelId,
        List<String> artifactKeys) {}
