package com.forgepilot.project.artifact;

import java.util.List;
import java.util.Set;

/**
 * 预置场景和产物顺序。不是工作流设计器，顺序在项目里可调，但日常提出需求时直接沿用。
 */
public final class SceneCatalog {

    public static final String FEATURE = "FEATURE";
    public static final String BUGFIX = "BUGFIX";

    public static final String REQUIREMENT = "REQUIREMENT";
    public static final String PROTOTYPE = "PROTOTYPE";
    public static final String VISUAL_DESIGN = "VISUAL_DESIGN";
    public static final String DESIGN = "DESIGN";
    public static final String CODING_PR = "CODING_PR";
    public static final String TEST = "TEST";
    public static final String ACCEPTANCE = "ACCEPTANCE";
    public static final String RELEASE = "RELEASE";
    public static final String DEFECT = "DEFECT";
    public static final String FIX_PR = "FIX_PR";
    public static final String REGRESSION = "REGRESSION";

    public static final List<String> FEATURE_KEYS =
            List.of(REQUIREMENT, PROTOTYPE, VISUAL_DESIGN, DESIGN, CODING_PR, TEST, ACCEPTANCE, RELEASE);
    public static final List<String> BUGFIX_KEYS = List.of(DEFECT, FIX_PR, REGRESSION, ACCEPTANCE, RELEASE);
    /** FEATURE 中可在场景配置里关闭的产物；关闭后不会被 sanitize 强行加回。 */
    public static final Set<String> FEATURE_OPTIONAL_KEYS = Set.of(PROTOTYPE, VISUAL_DESIGN);

    public static final Set<String> SCENE_KEYS = Set.of(FEATURE, BUGFIX);
    public static final Set<String> ALL_KEYS = Set.of(
            REQUIREMENT,
            PROTOTYPE,
            VISUAL_DESIGN,
            DESIGN,
            CODING_PR,
            TEST,
            ACCEPTANCE,
            RELEASE,
            DEFECT,
            FIX_PR,
            REGRESSION);

    public static final String DEFAULT_BRANCH_RULE = "fp/{requirementCode}";

    private SceneCatalog() {}

    public static boolean isKnownScene(String sceneKey) {
        return sceneKey != null && SCENE_KEYS.contains(sceneKey);
    }

    public static String normalizeScene(String sceneKey) {
        return BUGFIX.equals(sceneKey) ? BUGFIX : FEATURE;
    }

    public static String defaultName(String sceneKey) {
        return BUGFIX.equals(sceneKey) ? "缺陷修复" : "新功能";
    }

    public static List<String> defaultKeys(String sceneKey) {
        return BUGFIX.equals(sceneKey) ? BUGFIX_KEYS : FEATURE_KEYS;
    }

    public static boolean isOptionalKey(String sceneKey, String key) {
        return FEATURE.equals(normalizeScene(sceneKey)) && FEATURE_OPTIONAL_KEYS.contains(key);
    }

    public static String label(String key) {
        return switch (key == null ? "" : key) {
            case REQUIREMENT -> "需求说明";
            case PROTOTYPE -> "原型图";
            case VISUAL_DESIGN -> "设计稿";
            case DESIGN -> "设计文档";
            case CODING_PR -> "编码和 Draft PR";
            case TEST -> "测试结果";
            case ACCEPTANCE -> "验收";
            case RELEASE -> "发布";
            case DEFECT -> "缺陷说明";
            case FIX_PR -> "修复与 Draft PR";
            case REGRESSION -> "回归测试";
            default -> key == null ? "" : key;
        };
    }

    public static String group(String key) {
        return switch (key == null ? "" : key) {
            case REQUIREMENT, DEFECT -> "需求准备";
            case PROTOTYPE, VISUAL_DESIGN, DESIGN, CODING_PR, FIX_PR -> "设计与研发";
            case TEST, REGRESSION, ACCEPTANCE, RELEASE -> "验证与交付";
            default -> "设计与研发";
        };
    }

    public static String confirmLabel(String key) {
        return switch (key == null ? "" : key) {
            case REQUIREMENT -> "确认需求说明，进入原型图";
            case PROTOTYPE -> "确认原型图，进入设计稿";
            case VISUAL_DESIGN -> "确认设计稿，进入设计文档";
            case DESIGN -> "确认设计文档，开始编码";
            case CODING_PR -> "确认 Draft PR";
            case TEST -> "确认测试结果，进入验收";
            case ACCEPTANCE -> "确认验收，进入发布";
            case RELEASE -> "确认发布";
            case DEFECT -> "确认缺陷说明，开始修复";
            case FIX_PR -> "确认修复与 Draft PR";
            case REGRESSION -> "确认回归测试，进入验收";
            default -> "确认，进入下一环节";
        };
    }

    /**
     * 根据需求状态定位当前产物（不含原型图/设计稿确认记录时的回退）。
     * 设计中且没有更细的确认信息时，FEATURE 默认落在原型图。
     */
    public static String currentKey(
            String sceneKey,
            String status,
            boolean waitingApproval,
            boolean hasOpenDefects,
            boolean hasFixedDefects) {
        return currentKey(sceneKey, status, waitingApproval, hasOpenDefects, hasFixedDefects, Set.of(), false, false);
    }

    /**
     * @param confirmedKeys 已确认的产物键（如 PROTOTYPE、VISUAL_DESIGN、DESIGN）
     * @param hasPrototypeDraft 是否已有未确认的原型图草稿
     * @param hasLegacyDesign 是否已有设计文档且从未进入过新的原型图环节（用于兼容已在设计中的旧需求）
     */
    public static String currentKey(
            String sceneKey,
            String status,
            boolean waitingApproval,
            boolean hasOpenDefects,
            boolean hasFixedDefects,
            Set<String> confirmedKeys,
            boolean hasPrototypeDraft,
            boolean hasLegacyDesign) {
        if (waitingApproval) {
            // no-op: 当前产物仍是 CODING_PR / FIX_PR
        }
        String scene = normalizeScene(sceneKey);
        Set<String> confirmed = confirmedKeys == null ? Set.of() : confirmedKeys;
        if (status == null) {
            return firstKey(scene);
        }
        return switch (status) {
            case "待分析", "待需求评审" -> firstKey(scene);
            case "设计中", "待设计评审" -> designPhaseKey(scene, status, confirmed, hasPrototypeDraft, hasLegacyDesign);
            case "待开发", "开发中" -> BUGFIX.equals(scene) ? FIX_PR : CODING_PR;
            case "测试中" -> {
                if (BUGFIX.equals(scene)) {
                    yield REGRESSION;
                }
                if (hasOpenDefects || hasFixedDefects) {
                    yield TEST;
                }
                yield TEST;
            }
            case "待验收" -> ACCEPTANCE;
            case "已完成", "已发布" -> RELEASE;
            default -> firstKey(scene);
        };
    }

    private static String designPhaseKey(
            String scene,
            String status,
            Set<String> confirmed,
            boolean hasPrototypeDraft,
            boolean hasLegacyDesign) {
        if (BUGFIX.equals(scene)) {
            return DEFECT;
        }
        if ("待设计评审".equals(status)) {
            return DESIGN;
        }
        // 已有设计文档、且从未生成过原型图的旧需求，继续停留在设计文档，避免把进行中的设计打回原型图。
        if (hasLegacyDesign && !hasPrototypeDraft && !confirmed.contains(PROTOTYPE)) {
            return DESIGN;
        }
        if (!confirmed.contains(PROTOTYPE)) {
            return PROTOTYPE;
        }
        if (!confirmed.contains(VISUAL_DESIGN)) {
            return VISUAL_DESIGN;
        }
        return DESIGN;
    }

    public static String firstKey(String sceneKey) {
        return BUGFIX.equals(sceneKey) ? DEFECT : REQUIREMENT;
    }

    public static boolean isCodingKey(String key) {
        return CODING_PR.equals(key) || FIX_PR.equals(key);
    }

    public static boolean isTestKey(String key) {
        return TEST.equals(key) || REGRESSION.equals(key);
    }

    public static boolean isSpecKey(String key) {
        return REQUIREMENT.equals(key) || DEFECT.equals(key);
    }

    public static boolean isHtmlKey(String key) {
        return PROTOTYPE.equals(key) || VISUAL_DESIGN.equals(key);
    }

    /** FEATURE keys with optional UI steps included or removed. */
    public static List<String> featureKeys(boolean involvesUi) {
        if (involvesUi) {
            return FEATURE_KEYS;
        }
        return FEATURE_KEYS.stream().filter(key -> !FEATURE_OPTIONAL_KEYS.contains(key)).toList();
    }

    /**
     * From a scene key list, drop optional UI artifacts when involvesUi is false (FEATURE only).
     * When involvesUi is true/null, keep the scene list as-is (may already omit optionals).
     */
    public static List<String> snapshotKeys(String sceneKey, List<String> sceneKeys, Boolean involvesUi) {
        String scene = normalizeScene(sceneKey);
        List<String> base = sceneKeys == null || sceneKeys.isEmpty() ? defaultKeys(scene) : List.copyOf(sceneKeys);
        if (!FEATURE.equals(scene) || involvesUi == null || involvesUi) {
            return base;
        }
        return base.stream().filter(key -> !FEATURE_OPTIONAL_KEYS.contains(key)).toList();
    }

    public static boolean looksLikeHtml(String body) {
        if (body == null || body.isBlank()) {
            return false;
        }
        String trimmed = body.stripLeading().toLowerCase();
        return trimmed.startsWith("<!doctype html")
                || trimmed.startsWith("<html")
                || (trimmed.contains("<html") && trimmed.contains("</html>"))
                || (trimmed.contains("<body") && trimmed.contains("</body>"));
    }

    public static boolean looksLikeMarkdownVisual(String body) {
        if (body == null || body.isBlank() || looksLikeHtml(body)) {
            return false;
        }
        String trimmed = body.stripLeading();
        return trimmed.startsWith("#") || trimmed.contains("## ");
    }

    public static boolean isVersionedKey(String key) {
        return PROTOTYPE.equals(key) || VISUAL_DESIGN.equals(key);
    }

    public static String nextKey(List<String> keys, String current) {
        if (keys == null || keys.isEmpty()) {
            return null;
        }
        int idx = keys.indexOf(current);
        if (idx < 0 || idx + 1 >= keys.size()) {
            return null;
        }
        return keys.get(idx + 1);
    }
}
