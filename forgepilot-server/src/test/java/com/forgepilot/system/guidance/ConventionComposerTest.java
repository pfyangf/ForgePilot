package com.forgepilot.system.guidance;

import static org.assertj.core.api.Assertions.assertThat;

import com.forgepilot.system.guidance.ConventionComposer.ConventionItem;
import java.util.List;
import org.junit.jupiter.api.Test;

class ConventionComposerTest {

    @Test
    void moreSpecificTitleWinsAndUnmarkedDocumentsStayOut() {
        List<ConventionItem> composed = ConventionComposer.forAgent(List.of(
                new ConventionItem("PLATFORM", "提交说明", "平台要求写明动机", "CONVENTION", true, true),
                new ConventionItem("TENANT", "提交说明", "公司要求带工单号", "CONVENTION", true, true),
                new ConventionItem("PROJECT", "模块边界", "web 不直接访问支付库", "CONVENTION", true, true),
                new ConventionItem("PROJECT", "架构笔记", "给人看的长文", "DOCUMENT", true, false),
                new ConventionItem("TENANT", "停用规则", "不要注入", "CONVENTION", false, true)));

        assertThat(composed).extracting(ConventionItem::title).containsExactly("提交说明", "模块边界");
        assertThat(composed.get(0).body()).isEqualTo("公司要求带工单号");
    }

    @Test
    void forDraftKeepsLayeredConventionsAndSkipsOtherProjectUnlessPassed() {
        List<ConventionItem> composed = ConventionComposer.forDraft(List.of(
                new ConventionItem("PLATFORM", "提交说明", "平台要求写明动机", "CONVENTION", true, true),
                new ConventionItem("TENANT", "提交说明", "公司要求带工单号", "CONVENTION", true, false),
                new ConventionItem("PROJECT", "模块边界", "web 不直接访问支付库", "CONVENTION", true, true),
                new ConventionItem("PROJECT", "架构笔记", "给人看的长文", "DOCUMENT", true, false),
                new ConventionItem("PROJECT", "测试手册", "可注入的文档", "DOCUMENT", true, true),
                new ConventionItem("TENANT", "停用规则", "不要注入", "CONVENTION", false, true)));

        assertThat(composed).extracting(ConventionItem::body)
                .containsExactly(
                        "平台要求写明动机",
                        "公司要求带工单号",
                        "web 不直接访问支付库",
                        "可注入的文档");
        assertThat(composed).extracting(ConventionItem::title).doesNotContain("架构笔记", "停用规则");
    }
}
