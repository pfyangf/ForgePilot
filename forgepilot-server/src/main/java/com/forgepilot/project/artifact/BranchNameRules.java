package com.forgepilot.project.artifact;

import com.forgepilot.execution.branch.WorkingBranchNames;

/**
 * 把场景里配置的分支名规则展开为实际工作分支名。
 * 支持 {@code {requirementCode}}、{@code {taskCode}}、{@code {taskId}} 占位符。
 * 无法展开时回退到平台默认 {@code fp/{requirementCode}}。
 */
public final class BranchNameRules {

    private BranchNameRules() {}

    public static String apply(String rule, String requirementCode, String taskCode, String taskId) {
        String template = rule == null || rule.isBlank() ? SceneCatalog.DEFAULT_BRANCH_RULE : rule.trim();
        if (template.contains("{taskCode}") && (taskCode == null || taskCode.isBlank())) {
            return null;
        }
        if (template.contains("{taskId}") && (taskId == null || taskId.isBlank())) {
            return null;
        }
        String filled = template
                .replace("{requirementCode}", nullToEmpty(requirementCode))
                .replace("{taskCode}", nullToEmpty(taskCode))
                .replace("{taskId}", nullToEmpty(taskId));
        try {
            return WorkingBranchNames.sanitizeFull(filled);
        } catch (IllegalArgumentException ex) {
            return WorkingBranchNames.fromRequirementCode(requirementCode);
        }
    }

    public static String preview(String rule, String requirementCode) {
        String applied = apply(rule, requirementCode == null || requirementCode.isBlank() ? "REQ-DEMO-1" : requirementCode, "TASK-DEMO-1", "task-id");
        return applied == null ? WorkingBranchNames.fromRequirementCode(requirementCode) : applied;
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
