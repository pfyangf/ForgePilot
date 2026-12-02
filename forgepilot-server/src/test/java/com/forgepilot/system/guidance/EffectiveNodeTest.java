package com.forgepilot.system.guidance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.forgepilot.project.artifact.SceneCatalog;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class EffectiveNodeTest {

    @Test
    void labelsAndNormalizesKnownNodes() {
        assertThat(EffectiveNode.label(EffectiveNode.GLOBAL)).isEqualTo("全局");
        assertThat(EffectiveNode.label("requirement")).isEqualTo("需求");
        assertThat(EffectiveNode.label(EffectiveNode.DESIGN)).isEqualTo("设计");
        assertThat(EffectiveNode.label(EffectiveNode.ENGINEERING)).isEqualTo("研发");
        assertThat(EffectiveNode.label(EffectiveNode.TEST)).isEqualTo("测试");
        assertThat(EffectiveNode.label(EffectiveNode.RELEASE)).isEqualTo("验收与发布");
        assertThat(EffectiveNode.normalize(null)).isEqualTo(EffectiveNode.GLOBAL);
        assertThat(EffectiveNode.normalize(" design ")).isEqualTo(EffectiveNode.DESIGN);
        assertThatThrownBy(() -> EffectiveNode.normalize("CODING"))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("未知生效节点");
        assertThat(EffectiveNode.normalizeLoose("CODING")).isEqualTo(EffectiveNode.GLOBAL);
    }

    @Test
    void mapsPipelineArtifactKeysToEffectiveNodes() {
        assertThat(EffectiveNode.ofArtifact(SceneCatalog.REQUIREMENT)).isEqualTo(EffectiveNode.REQUIREMENT);
        assertThat(EffectiveNode.ofArtifact(SceneCatalog.DEFECT)).isEqualTo(EffectiveNode.REQUIREMENT);
        assertThat(EffectiveNode.ofArtifact(SceneCatalog.PROTOTYPE)).isEqualTo(EffectiveNode.DESIGN);
        assertThat(EffectiveNode.ofArtifact(SceneCatalog.VISUAL_DESIGN)).isEqualTo(EffectiveNode.DESIGN);
        assertThat(EffectiveNode.ofArtifact(SceneCatalog.DESIGN)).isEqualTo(EffectiveNode.DESIGN);
        assertThat(EffectiveNode.ofArtifact(SceneCatalog.CODING_PR)).isEqualTo(EffectiveNode.ENGINEERING);
        assertThat(EffectiveNode.ofArtifact(SceneCatalog.FIX_PR)).isEqualTo(EffectiveNode.ENGINEERING);
        assertThat(EffectiveNode.ofArtifact(SceneCatalog.TEST)).isEqualTo(EffectiveNode.TEST);
        assertThat(EffectiveNode.ofArtifact(SceneCatalog.REGRESSION)).isEqualTo(EffectiveNode.TEST);
        assertThat(EffectiveNode.ofArtifact(SceneCatalog.ACCEPTANCE)).isEqualTo(EffectiveNode.RELEASE);
        assertThat(EffectiveNode.ofArtifact(SceneCatalog.RELEASE)).isEqualTo(EffectiveNode.RELEASE);
        assertThat(EffectiveNode.ofArtifact("UNKNOWN")).isNull();
    }

    @Test
    void appliesGlobalPlusCurrentNodeOnly() {
        assertThat(EffectiveNode.appliesTo(EffectiveNode.GLOBAL, SceneCatalog.REQUIREMENT)).isTrue();
        assertThat(EffectiveNode.appliesTo(EffectiveNode.REQUIREMENT, SceneCatalog.REQUIREMENT)).isTrue();
        assertThat(EffectiveNode.appliesTo(EffectiveNode.REQUIREMENT, SceneCatalog.DEFECT)).isTrue();
        assertThat(EffectiveNode.appliesTo(EffectiveNode.ENGINEERING, SceneCatalog.REQUIREMENT)).isFalse();
        assertThat(EffectiveNode.appliesTo(EffectiveNode.TEST, SceneCatalog.REQUIREMENT)).isFalse();
        assertThat(EffectiveNode.appliesTo(EffectiveNode.RELEASE, SceneCatalog.REQUIREMENT)).isFalse();
        assertThat(EffectiveNode.appliesTo(EffectiveNode.DESIGN, SceneCatalog.PROTOTYPE)).isTrue();
        assertThat(EffectiveNode.appliesTo(EffectiveNode.DESIGN, SceneCatalog.CODING_PR)).isFalse();
        assertThat(EffectiveNode.appliesTo(EffectiveNode.ENGINEERING, SceneCatalog.CODING_PR)).isTrue();
        assertThat(EffectiveNode.appliesTo(EffectiveNode.TEST, SceneCatalog.REGRESSION)).isTrue();
        assertThat(EffectiveNode.appliesTo(EffectiveNode.RELEASE, SceneCatalog.ACCEPTANCE)).isTrue();
        assertThat(EffectiveNode.appliesTo(EffectiveNode.ENGINEERING, null)).isTrue();
        assertThat(EffectiveNode.appliesTo(EffectiveNode.ENGINEERING, "NOT_A_KEY")).isFalse();
        assertThat(EffectiveNode.appliesTo(EffectiveNode.GLOBAL, "NOT_A_KEY")).isTrue();
    }

    @Test
    void mapsDraftScenesAndTaskTypesToArtifactKeys() {
        assertThat(EffectiveNode.ofDraftScene("REQUIREMENT_ANALYSIS")).isEqualTo(SceneCatalog.REQUIREMENT);
        assertThat(EffectiveNode.ofDraftScene("DEFECT_DESCRIPTION")).isEqualTo(SceneCatalog.DEFECT);
        assertThat(EffectiveNode.ofDraftScene("PROTOTYPE_HTML")).isEqualTo(SceneCatalog.PROTOTYPE);
        assertThat(EffectiveNode.ofDraftScene("VISUAL_DESIGN")).isEqualTo(SceneCatalog.VISUAL_DESIGN);
        assertThat(EffectiveNode.ofDraftScene("DESIGN_REWRITE")).isEqualTo(SceneCatalog.DESIGN);
        assertThat(EffectiveNode.ofDraftScene("CODE_REVIEW")).isEqualTo(SceneCatalog.CODING_PR);
        assertThat(EffectiveNode.ofDraftScene("TEST_POINTS")).isEqualTo(SceneCatalog.TEST);
        assertThat(EffectiveNode.ofDraftScene("ACCEPTANCE")).isEqualTo(SceneCatalog.ACCEPTANCE);
        assertThat(EffectiveNode.ofDraftScene("RELEASE_NOTES")).isEqualTo(SceneCatalog.RELEASE);
        assertThat(EffectiveNode.ofTaskType("IMPLEMENT")).isEqualTo(SceneCatalog.CODING_PR);
        assertThat(EffectiveNode.ofTaskType("BUGFIX")).isEqualTo(SceneCatalog.FIX_PR);
        assertThat(EffectiveNode.ofTaskType("TEST")).isEqualTo(SceneCatalog.TEST);
        assertThat(EffectiveNode.ofTaskType("REVIEW")).isEqualTo(SceneCatalog.CODING_PR);
    }
}
