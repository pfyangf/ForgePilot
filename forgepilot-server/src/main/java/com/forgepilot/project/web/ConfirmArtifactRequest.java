package com.forgepilot.project.web;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.util.List;

public record ConfirmArtifactRequest(
        @Size(max = 256) String title,
        @Size(max = 500000, message = "内容过长，最多 {max} 个字符") String body,
        @Size(max = 8000) String comment,
        List<String> taskTitles,
        @Size(max = 64) String version,
        @Size(max = 20000) String notes,
        @Valid List<CreateReleaseRequest.ReleaseTargetRequest> targets) {}
