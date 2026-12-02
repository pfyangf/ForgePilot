package com.forgepilot.system.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.ConnectException;
import java.net.UnknownHostException;
import java.net.http.HttpTimeoutException;
import org.junit.jupiter.api.Test;

class UpstreamCallErrorsTest {

    @Test
    void describeTargetUsesHostAndPortAndIgnoresPath() {
        assertThat(UpstreamCallErrors.describeTarget("http://127.0.0.1:18080/v1")).isEqualTo("127.0.0.1:18080");
        assertThat(UpstreamCallErrors.describeTarget("https://api.example.com/v1")).isEqualTo("api.example.com:443");
        assertThat(UpstreamCallErrors.describeTarget("http://localhost/v1")).isEqualTo("localhost:80");
    }

    @Test
    void connectExceptionMentionsHostAndPlainReason() {
        String message = UpstreamCallErrors.modelCallFailed(
                "http://127.0.0.1:18080/v1", new ConnectException("Connection refused"));
        assertThat(message).isEqualTo("模型调用失败：无法连接 127.0.0.1:18080（连接被拒绝，请确认该地址有服务在监听）");
        assertThat(message).doesNotContain("ConnectException");
    }

    @Test
    void wrappedConnectExceptionIsStillExplained() {
        Exception wrapped = new RuntimeException("call failed", new ConnectException("Connection refused"));
        assertThat(UpstreamCallErrors.probeFailed("http://127.0.0.1:18081/v1", wrapped))
                .contains("127.0.0.1:18081")
                .contains("连接被拒绝");
    }

    @Test
    void otherFailuresStayPlainAndNeverLeakSecrets() {
        assertThat(UpstreamCallErrors.describeReason(new UnknownHostException("no-such-host")))
                .isEqualTo("无法解析主机名");
        assertThat(UpstreamCallErrors.describeReason(new HttpTimeoutException("timed out")))
                .isEqualTo("连接超时");
        String sanitized = UpstreamCallErrors.sanitize("upstream said Bearer sk-abcdefghijklmnopqrst and api_key=secret-token");
        assertThat(sanitized).doesNotContain("sk-abcdefghijklmnopqrst");
        assertThat(sanitized).doesNotContain("secret-token");
        assertThat(sanitized).contains("***");
    }

    @Test
    void userFacingSanitizesFreeTierRateLimitWithoutDumpingJsonOrTruncatingConsoleUrl() {
        String raw = "模型接口返回 HTTP 429：{\"error\":{\"code\":\"free_rate_limited\",\"message\":\"Free model capacity is limited right now. Retry shortly, or add credits for higher, more stable limits: https://www.orcarouter.ai/console\"}}";
        String message = UpstreamCallErrors.userFacing(raw);
        assertThat(message)
                .contains("当前免费模型额度已满")
                .contains("请稍后重试")
                .contains("https://www.orcarouter.ai/console")
                .doesNotContain("free_rate_limited")
                .doesNotContain("{\"error\"")
                .contains("不会自动更换模型")
                .contains("不会自动扣费");
        assertThat(message).doesNotContain("/consol。");
    }

    @Test
    void userFacingRepairsTruncatedOrcaRouterConsoleUrl() {
        String truncated = "模型接口返回 HTTP 429：{\"error\":{\"code\":\"free_rate_limited\",\"message\":\"Free model capacity is limited right now. Retry shortly, or add credits for higher, more stable limits: https://www.orcarouter.ai/consol";
        String message = UpstreamCallErrors.userFacing(truncated);
        assertThat(message).contains("https://www.orcarouter.ai/console");
        assertThat(message).doesNotEndWith("/consol");
        assertThat(message).doesNotContain("/consol ");
    }

    @Test
    void userFacingKeepsGeneric429HumanAndDoesNotInventBilling() {
        String message = UpstreamCallErrors.userFacing("模型接口返回 HTTP 429：Too Many Requests");
        assertThat(message).contains("请求过于频繁");
        assertThat(message).doesNotContain("充值");
        assertThat(message).doesNotContain("{");
    }
}
