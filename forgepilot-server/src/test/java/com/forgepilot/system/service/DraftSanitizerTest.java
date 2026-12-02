package com.forgepilot.system.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class DraftSanitizerTest {

    @Test
    void stripsLeakedInstructionsAndMetaCommentaryFromRequirementDraft() {
        String leaked = """
                我们需要回答中文简体，直接给出可编辑草稿正文，不要解释，不要 markdown 代码围栏包裹全文。必须将适用规约写入「规范与约束」：平台要求提交说明写明时机；公司要求提交说明附工单号。该需求可能与项目九九乘法表验证不完全匹配。不要用 markdown 围栏，请保持中文，保持编号 REQ-DEMO99-4。

                # 需求分析草稿

                ## 背景

                希望在现有九九乘法表练习页中增加五子棋对战。

                ## 目标

                两名玩家可以轮流落子并判定胜负。

                ## 规范与约束

                - 平台要求提交说明写明时机
                - 公司要求提交说明附工单号

                ## 待确认问题

                - 是否支持悔棋？
                """;

        String cleaned = DraftSanitizer.sanitize("REQUIREMENT_ANALYSIS", leaked);

        assertThat(cleaned)
                .startsWith("# 需求分析草稿")
                .contains("## 背景")
                .contains("增加五子棋对战")
                .contains("## 目标")
                .contains("## 待确认问题")
                .doesNotContain("我们需要回答中文简体")
                .doesNotContain("不要 markdown 代码围栏")
                .doesNotContain("必须将适用规约写入")
                .doesNotContain("该需求可能与项目")
                .doesNotContain("保持编号 REQ-DEMO99-4")
                .doesNotContain("规范与约束")
                .doesNotContain("提交说明写明时机")
                .doesNotContain("附工单号");
    }

    @Test
    void unwrapsOuterMarkdownFenceAndDropsPromptReplay() {
        String leaked = """
                ```markdown
                你是 ForgePilot 平台的研发助手。请一律使用简体中文（zh-CN）直接给出可编辑的草稿正文，不要解释你在做什么，不要使用 Markdown 代码围栏包裹全文。
                项目：九九乘法表验证
                适用规约（必须写入「规范与约束」，仅限当前项目合成结果）：
                - [PLATFORM] 提交说明：平台要求写明时机
                需求编号：REQ-DEMO99-4  标题：增加五子棋对战功能  状态：待分析
                任务：
                根据需求正文写出需求分析草稿，包含背景、目标、范围、关键约束和待确认问题。

                ## 背景

                用户希望增加五子棋对战。
                ```
                """;

        String cleaned = DraftSanitizer.sanitize("REQUIREMENT_ANALYSIS", leaked);

        assertThat(cleaned)
                .startsWith("## 背景")
                .contains("增加五子棋对战")
                .doesNotContain("你是 ForgePilot")
                .doesNotContain("不要使用 Markdown 代码围栏")
                .doesNotContain("适用规约（必须写入")
                .doesNotContain("根据需求正文写出需求分析草稿");
    }

    @Test
    void keepsDesignConventionSectionButStripsInstructionPreamble() {
        String leaked = """
                不要解释，不要 markdown 代码围栏包裹全文。

                # 设计文档

                ## 背景与目标

                实现五子棋对战。

                ## 规范与约束

                - 引用「提交说明」中的平台与公司规约，提交时写明时机并附工单号。
                - 棋盘交互使用简体中文提示。
                """;

        String cleaned = DraftSanitizer.sanitize("DESIGN_REWRITE", leaked);

        assertThat(cleaned)
                .startsWith("# 设计文档")
                .contains("## 规范与约束")
                .contains("引用「提交说明」")
                .doesNotContain("不要 markdown 代码围栏");
    }

    @Test
    void leavesCleanDraftUnchanged() {
        String draft = """
                # 需求分析草稿

                ## 背景

                现有页面只提供乘法表练习。

                ## 目标

                增加双人对战五子棋。
                """;
        assertThat(DraftSanitizer.sanitize("REQUIREMENT_ANALYSIS", draft)).isEqualTo(draft.trim());
    }
}
