package com.forgepilot.project.artifact;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SceneCatalogTest {

    @Test
    void featureAndBugfixHaveConfiguredOrders() {
        assertThat(SceneCatalog.defaultKeys("FEATURE"))
                .containsExactly(
                        "REQUIREMENT",
                        "PROTOTYPE",
                        "VISUAL_DESIGN",
                        "DESIGN",
                        "CODING_PR",
                        "TEST",
                        "ACCEPTANCE",
                        "RELEASE");
        assertThat(SceneCatalog.confirmLabel("REQUIREMENT")).contains("原型图");
        assertThat(SceneCatalog.confirmLabel("PROTOTYPE")).contains("设计稿");
        assertThat(SceneCatalog.group("PROTOTYPE")).isEqualTo("设计与研发");
        assertThat(SceneCatalog.group("VISUAL_DESIGN")).isEqualTo("设计与研发");
        assertThat(SceneCatalog.defaultKeys("BUGFIX"))
                .containsExactly("DEFECT", "FIX_PR", "REGRESSION", "ACCEPTANCE", "RELEASE");
        assertThat(SceneCatalog.group("DESIGN")).isEqualTo("设计与研发");
        assertThat(SceneCatalog.group("TEST")).isEqualTo("验证与交付");
        assertThat(SceneCatalog.confirmLabel("DESIGN")).contains("开始编码");
    }

    @Test
    void currentKeyFollowsStatusAndScene() {
        assertThat(SceneCatalog.currentKey("FEATURE", "待分析", false, false, false)).isEqualTo("REQUIREMENT");
        assertThat(SceneCatalog.currentKey("FEATURE", "设计中", false, false, false)).isEqualTo("PROTOTYPE");
        assertThat(SceneCatalog.currentKey("FEATURE", "待设计评审", false, false, false)).isEqualTo("DESIGN");
        assertThat(SceneCatalog.currentKey("FEATURE", "开发中", true, false, false)).isEqualTo("CODING_PR");
        assertThat(SceneCatalog.currentKey("FEATURE", "测试中", false, false, false)).isEqualTo("TEST");
        assertThat(SceneCatalog.currentKey("FEATURE", "待验收", false, false, false)).isEqualTo("ACCEPTANCE");
        assertThat(SceneCatalog.currentKey("FEATURE", "已完成", false, false, false)).isEqualTo("RELEASE");
        assertThat(SceneCatalog.currentKey("BUGFIX", "待分析", false, false, false)).isEqualTo("DEFECT");
        assertThat(SceneCatalog.currentKey("BUGFIX", "开发中", false, false, false)).isEqualTo("FIX_PR");
        assertThat(SceneCatalog.currentKey("BUGFIX", "测试中", false, false, false)).isEqualTo("REGRESSION");
        assertThat(SceneCatalog.normalizeScene(null)).isEqualTo("FEATURE");
        assertThat(SceneCatalog.currentKey(
                        "FEATURE", "设计中", false, false, false, java.util.Set.of(), false, true))
                .isEqualTo("DESIGN");
        assertThat(SceneCatalog.currentKey(
                        "FEATURE", "设计中", false, false, false, java.util.Set.of("PROTOTYPE"), true, false))
                .isEqualTo("VISUAL_DESIGN");
    }

    @Test
    void isHtmlKeyIncludesVisualDesign() {
        assertThat(SceneCatalog.isHtmlKey("PROTOTYPE")).isTrue();
        assertThat(SceneCatalog.isHtmlKey("VISUAL_DESIGN")).isTrue();
        assertThat(SceneCatalog.isHtmlKey("DESIGN")).isFalse();
    }

    @Test
    void snapshotKeysDropsOptionalUiWhenInvolvesUiFalse() {
        assertThat(SceneCatalog.featureKeys(false))
                .containsExactly("REQUIREMENT", "DESIGN", "CODING_PR", "TEST", "ACCEPTANCE", "RELEASE")
                .doesNotContain("PROTOTYPE", "VISUAL_DESIGN");
        assertThat(SceneCatalog.snapshotKeys("FEATURE", SceneCatalog.FEATURE_KEYS, false))
                .doesNotContain("PROTOTYPE", "VISUAL_DESIGN")
                .contains("DESIGN");
        assertThat(SceneCatalog.snapshotKeys("FEATURE", SceneCatalog.FEATURE_KEYS, true))
                .contains("PROTOTYPE", "VISUAL_DESIGN");
        assertThat(SceneCatalog.snapshotKeys("BUGFIX", SceneCatalog.BUGFIX_KEYS, false))
                .isEqualTo(SceneCatalog.BUGFIX_KEYS);
    }

    @Test
    void looksLikeHtmlDetectsDocuments() {
        assertThat(SceneCatalog.looksLikeHtml("<!DOCTYPE html><html></html>")).isTrue();
        assertThat(SceneCatalog.looksLikeHtml("# 设计稿\n视觉")).isFalse();
        assertThat(SceneCatalog.looksLikeMarkdownVisual("# 设计稿\n视觉")).isTrue();
    }
}
