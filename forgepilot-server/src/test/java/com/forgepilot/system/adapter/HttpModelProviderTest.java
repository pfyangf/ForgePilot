package com.forgepilot.system.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.forgepilot.system.domain.IntegrationSecret;
import com.forgepilot.system.domain.ModelProvider;
import com.forgepilot.system.persistence.IntegrationSecretMapper;
import com.forgepilot.system.persistence.ModelProviderMapper;
import com.forgepilot.system.port.ModelProviderPort.PlatformModelRequest;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;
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
    void extractTextFallsBackToReasoningContentWhenContentEmpty() throws Exception {
        assertThat(HttpModelProvider.extractText(
                        "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"\",\"reasoning_content\":\"最终答复\"}}]}"))
                .isEqualTo("最终答复");
        assertThat(HttpModelProvider.extractText(
                        "{\"choices\":[{\"message\":{\"content\":null,\"reasoning\":\"备用推理正文\"}}]}"))
                .isEqualTo("备用推理正文");
    }

    @Test
    void extractTextPrefersContentOverReasoning() throws Exception {
        assertThat(HttpModelProvider.extractText(
                        "{\"choices\":[{\"message\":{\"content\":\"可见正文\",\"reasoning_content\":\"思考过程\"}}]}"))
                .isEqualTo("可见正文");
    }

    @Test
    void summarizeShapeReportsLengthsAndFinishReasonWithoutBody() {
        String shape = HttpModelProvider.summarizeShape(
                "{\"id\":\"chatcmpl-1\",\"object\":\"chat.completion\",\"created\":1,\"model\":\"deepseek-v4.1-flash\","
                        + "\"choices\":[{\"finish_reason\":\"length\",\"message\":{\"role\":\"assistant\",\"content\":\"\","
                        + "\"reasoning_content\":\"secret-body-should-not-appear\"}}],"
                        + "\"usage\":{\"completion_tokens\":8192,\"completion_tokens_details\":{\"reasoning_tokens\":8192}}}",
                "sk-test-key");
        assertThat(shape)
                .contains("keys=id,object,created,model,choices,usage")
                .contains("finish_reason=length")
                .contains("message_keys=role,content,reasoning_content")
                .contains("content_len=0")
                .contains("reasoning_content_len=29")
                .contains("completion_tokens=8192")
                .contains("reasoning_tokens=8192")
                .doesNotContain("secret-body-should-not-appear");
    }

    @Test
    void normalizeApiKeyStripsWhitespaceAndBom() {
        assertThat(HttpModelProvider.normalizeApiKey("  sk-orca-demo  \n")).isEqualTo("sk-orca-demo");
        assertThat(HttpModelProvider.normalizeApiKey("\uFEFFsk-orca-demo")).isEqualTo("sk-orca-demo");
        assertThat(HttpModelProvider.normalizeApiKey("   ")).isEqualTo("");
        assertThat(HttpModelProvider.normalizeApiKey(null)).isEqualTo("");
    }

    @Test
    void completeSendsBrowserUserAgentAndStableOpenCodeSession() throws Exception {
        CapturedHeaders captured = new CapturedHeaders();
        HttpServer server = startServer("/inference/go/openai/v1/chat/completions", captured);
        try {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/inference/go/openai/v1";
            HttpModelProvider provider = provider("opencode", baseUrl, "OPENCODE_GO", "chat_completions");
            String first = provider.complete(
                    new PlatformModelRequest("opencode", "deepseek-v4.1-flash", "ping", "requirement:req-1"));
            String second = provider.complete(
                    new PlatformModelRequest("opencode", "deepseek-v4.1-flash", "pong", "requirement:req-1"));
            assertThat(first).isEqualTo("可用回复");
            assertThat(second).isEqualTo("可用回复");
            assertThat(captured.userAgent.get()).isEqualTo(UpstreamRequestHeaders.BROWSER_USER_AGENT);
            assertThat(captured.session.get())
                    .isEqualTo(UpstreamRequestHeaders.sessionId("requirement:req-1"))
                    .startsWith("ses_");
            assertThat(captured.calls.get()).isEqualTo(2);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void completeDoesNotSendSessionHeaderForOrcaRouter() throws Exception {
        CapturedHeaders captured = new CapturedHeaders();
        HttpServer server = startServer("/v1/chat/completions", captured);
        try {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/v1";
            HttpModelProvider provider = provider("orca", baseUrl, "ORCA_ROUTER", "chat_completions");
            assertThat(provider.complete(new PlatformModelRequest("orca", "free-model", "ping", "requirement:req-1")))
                    .isEqualTo("可用回复");
            assertThat(captured.userAgent.get()).isEqualTo(UpstreamRequestHeaders.BROWSER_USER_AGENT);
            assertThat(captured.session.get()).isNull();
        } finally {
            server.stop(0);
        }
    }

    private static HttpModelProvider provider(String id, String baseUrl, String type, String wire) {
        ModelProviderMapper modelProviderMapper = mock(ModelProviderMapper.class);
        IntegrationSecretMapper secretMapper = mock(IntegrationSecretMapper.class);
        ModelProvider modelProvider = new ModelProvider();
        modelProvider.setId(id);
        modelProvider.setName(type);
        modelProvider.setProviderType(type);
        modelProvider.setBaseUrl(baseUrl);
        modelProvider.setUpstreamWireApi(wire);
        modelProvider.setEnabled(true);
        modelProvider.setSecretId("secret-" + id);
        when(modelProviderMapper.selectById(id)).thenReturn(modelProvider);
        IntegrationSecret secret = new IntegrationSecret();
        secret.setId("secret-" + id);
        secret.setCiphertext("sk-test-key".getBytes(StandardCharsets.UTF_8));
        when(secretMapper.selectById("secret-" + id)).thenReturn(secret);
        HttpClient client = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(5))
                .build();
        return new HttpModelProvider(modelProviderMapper, secretMapper, new ObjectMapper(), client);
    }

    private static HttpServer startServer(String path, CapturedHeaders captured) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext(path, exchange -> {
            captured.calls.set(captured.calls.get() + 1);
            captured.userAgent.set(exchange.getRequestHeaders().getFirst("User-Agent"));
            captured.session.set(exchange.getRequestHeaders().getFirst("x-opencode-session"));
            byte[] body = "{\"choices\":[{\"message\":{\"content\":\"可用回复\"}}]}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        return server;
    }

    private static final class CapturedHeaders {
        private final AtomicReference<String> userAgent = new AtomicReference<>();
        private final AtomicReference<String> session = new AtomicReference<>();
        private final AtomicReference<Integer> calls = new AtomicReference<>(0);
    }
}
