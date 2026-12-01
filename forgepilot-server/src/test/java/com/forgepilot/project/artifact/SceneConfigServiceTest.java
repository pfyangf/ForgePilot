package com.forgepilot.project.artifact;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class SceneConfigServiceTest {

    @Test
    void sanitizeKeysKeepsOptionalKeysOmittedAndDoesNotAppendThemAfterRelease() {
        assertThat(SceneConfigService.sanitizeKeys(
                        "FEATURE",
                        List.of("REQUIREMENT", "DESIGN", "CODING_PR", "TEST", "ACCEPTANCE", "RELEASE")))
                .containsExactly("REQUIREMENT", "DESIGN", "CODING_PR", "TEST", "ACCEPTANCE", "RELEASE")
                .doesNotContain("PROTOTYPE", "VISUAL_DESIGN");
        assertThat(SceneConfigService.sanitizeKeys(
                        "FEATURE",
                        List.of(
                                "REQUIREMENT",
                                "PROTOTYPE",
                                "VISUAL_DESIGN",
                                "DESIGN",
                                "CODING_PR",
                                "TEST",
                                "ACCEPTANCE",
                                "RELEASE")))
                .containsExactly(
                        "REQUIREMENT",
                        "PROTOTYPE",
                        "VISUAL_DESIGN",
                        "DESIGN",
                        "CODING_PR",
                        "TEST",
                        "ACCEPTANCE",
                        "RELEASE");
        assertThat(SceneConfigService.sanitizeKeys(
                        "BUGFIX", List.of("DEFECT", "PROTOTYPE", "FIX_PR", "REGRESSION", "ACCEPTANCE", "RELEASE")))
                .containsExactly("DEFECT", "PROTOTYPE", "FIX_PR", "REGRESSION", "ACCEPTANCE", "RELEASE");
    }
}
