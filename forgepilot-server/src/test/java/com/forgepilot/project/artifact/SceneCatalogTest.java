package com.forgepilot.project.artifact;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SceneCatalogTest {

    @Test
    void featureAndBugfixHaveConfiguredOrders() {
        assertThat(SceneCatalog.defaultKeys("FEATURE"))
                .containsExactly("REQUIREMENT", "DESIGN", "CODING_PR", "TEST", "ACCEPTANCE", "RELEASE");
        assertThat(SceneCatalog.defaultKeys("BUGFIX"))
                .containsExactly("DEFECT", "FIX_PR", "REGRESSION", "ACCEPTANCE", "RELEASE");
        assertThat(SceneCatalog.group("DESIGN")).isEqualTo("设计与研发");
        assertThat(SceneCatalog.group("TEST")).isEqualTo("验证与交付");
        assertThat(SceneCatalog.confirmLabel("DESIGN")).contains("开始编码");
    }

    @Test
    void currentKeyFollowsStatusAndScene() {
        assertThat(SceneCatalog.currentKey("FEATURE", "待分析", false, false, false)).isEqualTo("REQUIREMENT");
        assertThat(SceneCatalog.currentKey("FEATURE", "待设计评审", false, false, false)).isEqualTo("DESIGN");
        assertThat(SceneCatalog.currentKey("FEATURE", "开发中", true, false, false)).isEqualTo("CODING_PR");
        assertThat(SceneCatalog.currentKey("FEATURE", "测试中", false, false, false)).isEqualTo("TEST");
        assertThat(SceneCatalog.currentKey("FEATURE", "待验收", false, false, false)).isEqualTo("ACCEPTANCE");
        assertThat(SceneCatalog.currentKey("FEATURE", "已完成", false, false, false)).isEqualTo("RELEASE");
        assertThat(SceneCatalog.currentKey("BUGFIX", "待分析", false, false, false)).isEqualTo("DEFECT");
        assertThat(SceneCatalog.currentKey("BUGFIX", "开发中", false, false, false)).isEqualTo("FIX_PR");
        assertThat(SceneCatalog.currentKey("BUGFIX", "测试中", false, false, false)).isEqualTo("REGRESSION");
        assertThat(SceneCatalog.normalizeScene(null)).isEqualTo("FEATURE");
    }
}
