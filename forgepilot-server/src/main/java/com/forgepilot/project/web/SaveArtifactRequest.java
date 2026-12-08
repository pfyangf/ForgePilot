package com.forgepilot.project.web;

import jakarta.validation.constraints.Size;
import java.util.List;

public record SaveArtifactRequest(
        @Size(max = 256) String title,
        @Size(max = 500000, message = "内容过长，最多 {max} 个字符") String body,
        List<String> taskTitles) {

    public SaveArtifactRequest(String title, String body) {
        this(title, body, null);
    }
}
