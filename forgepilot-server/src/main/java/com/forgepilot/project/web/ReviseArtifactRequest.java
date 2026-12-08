package com.forgepilot.project.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ReviseArtifactRequest(
        @NotBlank @Size(max = 8000) String instruction,
        @Size(max = 500000, message = "内容过长，最多 {max} 个字符") String body) {}
