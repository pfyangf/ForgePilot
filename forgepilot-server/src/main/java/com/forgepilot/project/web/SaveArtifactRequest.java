package com.forgepilot.project.web;

import jakarta.validation.constraints.Size;
import java.util.List;

public record SaveArtifactRequest(
        @Size(max = 256) String title,
        @Size(max = 20000) String body,
        List<String> taskTitles) {

    public SaveArtifactRequest(String title, String body) {
        this(title, body, null);
    }
}
