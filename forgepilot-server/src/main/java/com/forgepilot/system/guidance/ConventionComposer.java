package com.forgepilot.system.guidance;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 任务启动时把平台、租户、项目三层规约合成一份。
 * 标题相同视为冲突，更具体的一层覆盖上一层；标题不同的规则全部保留。
 * 未启用，或未标记进入 Agent 上下文的条目不会注入。
 */
public final class ConventionComposer {

    private ConventionComposer() {
    }

    public static List<ConventionItem> forAgent(List<ConventionItem> items) {
        Map<String, ConventionItem> composed = new LinkedHashMap<>();
        for (String scope : List.of("PLATFORM", "TENANT", "PROJECT")) {
            for (ConventionItem item : items) {
                if (!scope.equals(item.scope()) || !item.enabled() || !item.includeInAgent()) {
                    continue;
                }
                composed.put(item.title(), item);
            }
        }
        return new ArrayList<>(composed.values());
    }

    /**
     * 设计/需求草稿用的规约：启用的 CONVENTION 一律纳入；DOCUMENT 仅在标记进入 Agent 时纳入。
     * 按平台 → 租户 → 本项目分层，保留不同层次的同名条目，避免只剩最具体一层。
     * 调用方必须只传入当前项目合成范围内的条目，不得带入其他项目的项目层规约。
     */
    public static List<ConventionItem> forDraft(List<ConventionItem> items) {
        Map<String, ConventionItem> composed = new LinkedHashMap<>();
        for (String scope : List.of("PLATFORM", "TENANT", "PROJECT")) {
            for (ConventionItem item : items) {
                if (!scope.equals(item.scope()) || !item.enabled() || !includeInDraft(item)) {
                    continue;
                }
                composed.put(scope + "\0" + item.title(), item);
            }
        }
        return new ArrayList<>(composed.values());
    }

    private static boolean includeInDraft(ConventionItem item) {
        String kind = item.kind() == null || item.kind().isBlank() ? "CONVENTION" : item.kind();
        if ("CONVENTION".equals(kind)) {
            return true;
        }
        return "DOCUMENT".equals(kind) && item.includeInAgent();
    }

    public record ConventionItem(
            String scope,
            String title,
            String body,
            String kind,
            boolean enabled,
            boolean includeInAgent,
            String effectiveNode) {
        public ConventionItem(
                String scope, String title, String body, String kind, boolean enabled, boolean includeInAgent) {
            this(scope, title, body, kind, enabled, includeInAgent, "GLOBAL");
        }

        public ConventionItem(String scope, String title, String body, boolean enabled, boolean includeInAgent) {
            this(scope, title, body, "CONVENTION", enabled, includeInAgent, "GLOBAL");
        }
    }
}
