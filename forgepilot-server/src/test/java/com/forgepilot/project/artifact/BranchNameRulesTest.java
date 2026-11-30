package com.forgepilot.project.artifact;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class BranchNameRulesTest {

    @Test
    void expandsRequirementCodeAndFallsBack() {
        assertThat(BranchNameRules.apply("fp/{requirementCode}", "REQ-DEMO99-3", null, null))
                .isEqualTo("fp/REQ-DEMO99-3");
        assertThat(BranchNameRules.apply("fix/{requirementCode}", "REQ-DEMO99-3", "TASK-1", "t1"))
                .startsWith("fix/");
        assertThat(BranchNameRules.apply("fp/{taskCode}", "REQ-DEMO99-3", null, null)).isNull();
        assertThat(BranchNameRules.apply("fp/{taskCode}", "REQ-DEMO99-3", "TASK-DEMO99-7", null))
                .isEqualTo("fp/TASK-DEMO99-7");
        assertThat(BranchNameRules.preview("", "REQ-DEMO-1")).isEqualTo("fp/REQ-DEMO-1");
    }
}
