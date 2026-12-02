package com.forgepilot.system.guidance;

import com.forgepilot.project.artifact.SceneCatalog;
import java.util.List;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * 规约的生效节点。取值与流水线产物键对应，而不是另起一套流程分类。
 * <ul>
 *   <li>{@code GLOBAL}：每个产物节点都生效</li>
 *   <li>{@code REQUIREMENT}：需求说明、缺陷说明</li>
 *   <li>{@code DESIGN}：原型图、设计稿、设计文档</li>
 *   <li>{@code ENGINEERING}：编码和 Draft PR、修复与 Draft PR、代码评审</li>
 *   <li>{@code TEST}：测试结果、回归测试</li>
 *   <li>{@code RELEASE}：验收、发布</li>
 * </ul>
 */
public final class EffectiveNode {

    public static final String GLOBAL = "GLOBAL";
    public static final String REQUIREMENT = "REQUIREMENT";
    public static final String DESIGN = "DESIGN";
    public static final String ENGINEERING = "ENGINEERING";
    public static final String TEST = "TEST";
    public static final String RELEASE = "RELEASE";

    public static final List<String> VALUES = List.of(GLOBAL, REQUIREMENT, DESIGN, ENGINEERING, TEST, RELEASE);

    private EffectiveNode() {}

    public static String label(String node) {
        return switch (normalizeLoose(node)) {
            case REQUIREMENT -> "需求";
            case DESIGN -> "设计";
            case ENGINEERING -> "研发";
            case TEST -> "测试";
            case RELEASE -> "验收与发布";
            default -> "全局";
        };
    }

    /** 写入时校验：空值视为全局，未知值拒绝。 */
    public static String normalize(String node) {
        if (node == null || node.isBlank()) {
            return GLOBAL;
        }
        String value = node.trim().toUpperCase(Locale.ROOT);
        if (!VALUES.contains(value)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "未知生效节点");
        }
        return value;
    }

    /** 读取时容错：空或未知按全局处理，避免旧数据把文档引用滤空。 */
    public static String normalizeLoose(String node) {
        if (node == null || node.isBlank()) {
            return GLOBAL;
        }
        String value = node.trim().toUpperCase(Locale.ROOT);
        return VALUES.contains(value) ? value : GLOBAL;
    }

    /** 产物键所属的生效节点；未知产物键返回 {@code null}，筛选时只保留全局。 */
    public static String ofArtifact(String artifactKey) {
        if (artifactKey == null || artifactKey.isBlank()) {
            return null;
        }
        return switch (artifactKey.trim()) {
            case SceneCatalog.REQUIREMENT, SceneCatalog.DEFECT -> REQUIREMENT;
            case SceneCatalog.PROTOTYPE, SceneCatalog.VISUAL_DESIGN, SceneCatalog.DESIGN -> DESIGN;
            case SceneCatalog.CODING_PR, SceneCatalog.FIX_PR -> ENGINEERING;
            case SceneCatalog.TEST, SceneCatalog.REGRESSION -> TEST;
            case SceneCatalog.ACCEPTANCE, SceneCatalog.RELEASE -> RELEASE;
            default -> null;
        };
    }

    /** 草稿生成场景对应的当前产物键。 */
    public static String ofDraftScene(String scene) {
        if (scene == null || scene.isBlank()) {
            return SceneCatalog.REQUIREMENT;
        }
        return switch (scene.trim().toUpperCase(Locale.ROOT)) {
            case "REQUIREMENT_ANALYSIS", "REQUIREMENT_REVIEW" -> SceneCatalog.REQUIREMENT;
            case "DEFECT_DESCRIPTION" -> SceneCatalog.DEFECT;
            case "PROTOTYPE_HTML" -> SceneCatalog.PROTOTYPE;
            case "VISUAL_DESIGN" -> SceneCatalog.VISUAL_DESIGN;
            case "DESIGN_REWRITE", "DESIGN_REVIEW" -> SceneCatalog.DESIGN;
            case "TASK_BRIEF", "CODE_REVIEW" -> SceneCatalog.CODING_PR;
            case "TEST_POINTS" -> SceneCatalog.TEST;
            case "ACCEPTANCE" -> SceneCatalog.ACCEPTANCE;
            case "RELEASE_NOTES" -> SceneCatalog.RELEASE;
            default -> scene.trim();
        };
    }

    /** 编码任务类型对应的当前产物键。 */
    public static String ofTaskType(String taskType) {
        if ("BUGFIX".equals(taskType)) {
            return SceneCatalog.FIX_PR;
        }
        if ("TEST".equals(taskType)) {
            return SceneCatalog.TEST;
        }
        return SceneCatalog.CODING_PR;
    }

    /**
     * 某条规约是否对指定产物键生效。
     * 全局始终生效；产物键为空时不过滤（例如管理端查看全部合成）。
     */
    public static boolean appliesTo(String effectiveNode, String artifactKey) {
        String node = normalizeLoose(effectiveNode);
        if (GLOBAL.equals(node)) {
            return true;
        }
        if (artifactKey == null || artifactKey.isBlank()) {
            return true;
        }
        return node.equals(ofArtifact(artifactKey));
    }
}
