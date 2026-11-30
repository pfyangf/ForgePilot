package com.forgepilot.project.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ReviseArtifactRequest(
        @NotBlank @Size(max = 8000) String instruction,
        @Size(max = 20000) String body) {}
