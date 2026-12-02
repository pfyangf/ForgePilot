package com.forgepilot.system.adapter;

import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;

/**
 * 上游模型请求的公共头。OpenCode Go 在缺少 {@code x-opencode-session} 时会返回
 * HTTP 400 MissingSessionID；默认 Java User-Agent 可能被 Cloudflare 拦截。
 */
public final class UpstreamRequestHeaders {

    public static final String SESSION_HEADER = "x-opencode-session";
    public static final String BROWSER_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";

    private UpstreamRequestHeaders() {}

    public static void apply(HttpRequest.Builder builder, String baseUrl, String providerType, String conversationKey) {
        if (builder == null) {
            throw new IllegalArgumentException("request builder is required");
        }
        builder.setHeader("User-Agent", BROWSER_USER_AGENT);
        if (requiresOpenCodeSession(baseUrl, providerType)) {
            builder.setHeader(SESSION_HEADER, sessionId(conversationKey));
        }
    }

    public static boolean requiresOpenCodeSession(String baseUrl, String providerType) {
        String type = providerType == null ? "" : providerType.trim().toUpperCase(Locale.ROOT);
        if (type.contains("OPENCODE")) {
            return true;
        }
        if (baseUrl == null || baseUrl.isBlank()) {
            return false;
        }
        String normalized = baseUrl.trim().toLowerCase(Locale.ROOT);
        return normalized.contains("opencode.ai") && normalized.contains("/inference/go");
    }

    /**
     * 由需求 / 任务 / job 等对话范围生成稳定的 {@code ses_...}。同一范围多次调用保持不变。
     */
    public static String sessionId(String conversationKey) {
        String seed = conversationKey == null || conversationKey.isBlank() ? "anonymous" : conversationKey.strip();
        byte[] hash = sha256(seed.getBytes(StandardCharsets.UTF_8));
        StringBuilder hex = new StringBuilder(32);
        for (int i = 0; i < 16; i++) {
            hex.append(String.format("%02x", hash[i]));
        }
        return "ses_" + hex;
    }

    private static byte[] sha256(byte[] input) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(input);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is required", ex);
        }
    }
}
