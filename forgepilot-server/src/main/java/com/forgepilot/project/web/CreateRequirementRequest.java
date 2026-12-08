package com.forgepilot.project.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateRequirementRequest(
        @NotBlank @Size(max = 256) String title,
        @Size(max = 20000) String description,
        @Size(max = 20000) String background,
        @Size(max = 20000) String scope,
        @Size(max = 20000) String acceptance,
        @Pattern(regexp = "HIGH|MEDIUM|LOW", message = "优先级必须是 HIGH、MEDIUM 或 LOW") String priority,
        String ownerId,
        @Pattern(regexp = "FEATURE|BUGFIX", message = "场景必须是 FEATURE 或 BUGFIX") String sceneKey,
        /** FEATURE only: when false, snapshot keys without PROTOTYPE/VISUAL_DESIGN. Null/true = keep scene keys. */
        Boolean involvesUi) {

    public CreateRequirementRequest(
            String title,
            String description,
            String background,
            String scope,
            String acceptance,
            String priority,
            String ownerId) {
        this(title, description, background, scope, acceptance, priority, ownerId, "FEATURE", true);
    }

    public CreateRequirementRequest(
            String title,
            String description,
            String background,
            String scope,
            String acceptance,
            String priority,
            String ownerId,
            String sceneKey) {
        this(title, description, background, scope, acceptance, priority, ownerId, sceneKey, true);
    }
}
