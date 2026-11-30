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
    public static final String DESIGN = "DESIGN";
    public static final String CODING_PR = "CODING_PR";
    public static final String TEST = "TEST";
    public static final String ACCEPTANCE = "ACCEPTANCE";
    public static final String RELEASE = "RELEASE";
    public static final String DEFECT = "DEFECT";
    public static final String FIX_PR = "FIX_PR";
    public static final String REGRESSION = "REGRESSION";

    public static final List<String> FEATURE_KEYS =
            List.of(REQUIREMENT, DESIGN, CODING_PR, TEST, ACCEPTANCE, RELEASE);
    public static final List<String> BUGFIX_KEYS = List.of(DEFECT, FIX_PR, REGRESSION, ACCEPTANCE, RELEASE);

    public static final Set<String> SCENE_KEYS = Set.of(FEATURE, BUGFIX);
    public static final Set<String> ALL_KEYS = Set.of(
            REQUIREMENT, DESIGN, CODING_PR, TEST, ACCEPTANCE, RELEASE, DEFECT, FIX_PR, REGRESSION);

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

    public static String label(String key) {
        return switch (key == null ? "" : key) {
            case REQUIREMENT -> "需求说明";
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
            case DESIGN, CODING_PR, FIX_PR -> "设计与研发";
            case TEST, REGRESSION, ACCEPTANCE, RELEASE -> "验证与交付";
            default -> "设计与研发";
        };
    }

    public static String confirmLabel(String key) {
        return switch (key == null ? "" : key) {
            case REQUIREMENT -> "确认需求说明，生成设计文档";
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
     * 根据需求状态和任务情况，定位当前应确认的产物。
     */
    public static String currentKey(
            String sceneKey,
            String status,
            boolean waitingApproval,
            boolean hasOpenDefects,
            boolean hasFixedDefects) {
        // waitingApproval 仍用于调用方区分「编码中 / 待确认 PR」，产物键本身相同。
        if (waitingApproval) {
            // no-op: 当前产物仍是 CODING_PR / FIX_PR
        }
        String scene = normalizeScene(sceneKey);
        if (status == null) {
            return firstKey(scene);
        }
        return switch (status) {
            case "待分析", "待需求评审" -> firstKey(scene);
            case "设计中", "待设计评审" -> BUGFIX.equals(scene) ? DEFECT : DESIGN;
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
}
