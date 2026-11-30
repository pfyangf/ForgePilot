package com.forgepilot.system.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class HttpModelProviderTest {

    @Test
    void extractTextReadsChatCompletionsAndResponses() throws Exception {
        assertThat(HttpModelProvider.extractText(
                        "{\"choices\":[{\"message\":{\"content\":\"审核意见正文\"}}]}"))
                .isEqualTo("审核意见正文");
        assertThat(HttpModelProvider.extractText("{\"output_text\":\"发布说明\"}")).isEqualTo("发布说明");
        assertThat(HttpModelProvider.extractText(
                        "{\"output\":[{\"content\":[{\"type\":\"output_text\",\"text\":\"第一段\"},{\"text\":\"第二段\"}]}]}"))
                .isEqualTo("第一段\n第二段");
    }

    @Test
    void extractTextReadsContentArrays() throws Exception {
        assertThat(HttpModelProvider.extractText(
                        "{\"choices\":[{\"message\":{\"content\":[{\"type\":\"text\",\"text\":\"数组正文\"}]}}]}"))
                .isEqualTo("数组正文");
        assertThat(HttpModelProvider.extractText(
                        "{\"output\":[{\"type\":\"message\",\"content\":[{\"type\":\"output_text\",\"text\":\"设计文档\"}]}]}"))
                .isEqualTo("设计文档");
    }

    @Test
    void normalizeApiKeyStripsWhitespaceAndBom() {
        assertThat(HttpModelProvider.normalizeApiKey("  sk-orca-demo  \n")).isEqualTo("sk-orca-demo");
        assertThat(HttpModelProvider.normalizeApiKey("\uFEFFsk-orca-demo")).isEqualTo("sk-orca-demo");
        assertThat(HttpModelProvider.normalizeApiKey("   ")).isEqualTo("");
        assertThat(HttpModelProvider.normalizeApiKey(null)).isEqualTo("");
    }
}
