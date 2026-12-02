package com.forgepilot.system.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpRequest;
import org.junit.jupiter.api.Test;

class UpstreamRequestHeadersTest {

    private static final String GO_URL = "https://opencode.ai/inference/go/openai/v1";

    @Test
    void sessionIdIsStableForTheSameConversationAndPrefixed() {
        String first = UpstreamRequestHeaders.sessionId("requirement:req-1");
        String second = UpstreamRequestHeaders.sessionId("requirement:req-1");
        String other = UpstreamRequestHeaders.sessionId("requirement:req-2");
        assertThat(first).isEqualTo(second);
        assertThat(first).startsWith("ses_").hasSize(36).isLowerCase();
        assertThat(other).isNotEqualTo(first).startsWith("ses_");
    }

    @Test
    void detectsOpenCodeGoByUrlOrProviderType() {
        assertThat(UpstreamRequestHeaders.requiresOpenCodeSession(GO_URL, "OPENAI_COMPAT")).isTrue();
        assertThat(UpstreamRequestHeaders.requiresOpenCodeSession(
                        "https://opencode.ai/inference/go/openai/v1/", "HTTP"))
                .isTrue();
        assertThat(UpstreamRequestHeaders.requiresOpenCodeSession("https://example.com/v1", "OPENCODE_GO"))
                .isTrue();
        assertThat(UpstreamRequestHeaders.requiresOpenCodeSession("https://opencode.ai/inference", "HTTP"))
                .isFalse();
        assertThat(UpstreamRequestHeaders.requiresOpenCodeSession(
                        "https://orcarouter.ai/v1", "ORCA_ROUTER"))
                .isFalse();
    }

    @Test
    void applyAddsBrowserUserAgentAndGoSessionHeader() {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(GO_URL + "/chat/completions"));
        UpstreamRequestHeaders.apply(builder, GO_URL, "OPENAI_COMPAT", "task:task-9");
        HttpRequest request = builder.GET().build();
        assertThat(request.headers().firstValue("User-Agent"))
                .contains(UpstreamRequestHeaders.BROWSER_USER_AGENT);
        assertThat(request.headers().firstValue(UpstreamRequestHeaders.SESSION_HEADER))
                .contains(UpstreamRequestHeaders.sessionId("task:task-9"));
    }

    @Test
    void applyDoesNotSendSessionHeaderForOtherProviders() {
        String orca = "https://api.orcarouter.ai/v1";
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(orca + "/chat/completions"));
        UpstreamRequestHeaders.apply(builder, orca, "ORCA_ROUTER", "requirement:req-1");
        HttpRequest request = builder.GET().build();
        assertThat(request.headers().firstValue("User-Agent"))
                .contains(UpstreamRequestHeaders.BROWSER_USER_AGENT);
        assertThat(request.headers().firstValue(UpstreamRequestHeaders.SESSION_HEADER)).isEmpty();
    }
}
