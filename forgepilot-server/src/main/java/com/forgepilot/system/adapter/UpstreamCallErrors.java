package com.forgepilot.system.adapter;

import java.net.ConnectException;
import java.net.http.HttpTimeoutException;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** User-facing upstream call errors. Never include API keys or other secrets. */
public final class UpstreamCallErrors {

    private static final Pattern URL_PATTERN = Pattern.compile("https?://[^\\s\"'<>\\\\]+");
    private static final Pattern JSON_OBJECT = Pattern.compile("\\{.*\\}", Pattern.DOTALL);
    private static final int MAX_PLAIN_MESSAGE = 240;

    private UpstreamCallErrors() {}

    public static String modelCallFailed(String baseUrl, Throwable error) {
        return "模型调用失败：" + describe(baseUrl, error);
    }

    public static String probeFailed(String baseUrl, Throwable error) {
        return "接口测试失败：" + describe(baseUrl, error);
    }

    public static String describe(String baseUrl, Throwable error) {
        String target = describeTarget(baseUrl);
        String reason = describeReason(error);
        if (target.isBlank()) {
            return reason;
        }
        return "无法连接 " + target + "（" + reason + "）";
    }

    public static String describeTarget(String baseUrl) {
        if (baseUrl == null || baseUrl.isBlank()) {
            return "";
        }
        try {
            URI uri = URI.create(baseUrl.trim());
            String host = uri.getHost();
            if (host == null || host.isBlank()) {
                return "";
            }
            int port = uri.getPort();
            if (port < 0) {
                String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
                port = "https".equals(scheme) ? 443 : 80;
            }
            return host + ":" + port;
        } catch (Exception ex) {
            return "";
        }
    }

    public static String describeReason(Throwable error) {
        Throwable current = error;
        while (current != null) {
            if (current instanceof ConnectException) {
                String message = current.getMessage();
                if (message != null && message.toLowerCase(Locale.ROOT).contains("unreachable")) {
                    return "网络不可达，可尝试强制使用 IPv4";
                }
                if (message != null && (message.toLowerCase(Locale.ROOT).contains("refused")
                        || message.toLowerCase(Locale.ROOT).contains("connection refused"))) {
                    return "连接被拒绝，请确认该地址有服务在监听";
                }
                return "无法建立连接";
            }
            if (current instanceof UnknownHostException) {
                return "无法解析主机名";
            }
            if (current instanceof HttpTimeoutException || current instanceof SocketTimeoutException) {
                return "连接超时";
            }
            current = current.getCause();
        }
        String message = rootMessage(error);
        if (message == null || message.isBlank()) {
            return error == null ? "未知错误" : error.getClass().getSimpleName();
        }
        return userFacing(message);
    }

    private static String rootMessage(Throwable error) {
        Throwable current = error;
        String last = null;
        while (current != null) {
            if (current.getMessage() != null && !current.getMessage().isBlank()) {
                last = current.getMessage();
            }
            current = current.getCause();
        }
        return last;
    }

    public static String userFacing(String message) {
        String text = message == null ? "" : message;
        String rateLimited = rateLimitMessage(text);
        if (rateLimited != null) {
            return rateLimited;
        }
        String sanitized = sanitize(text);
        return sanitized == null || sanitized.isBlank() ? "生成失败，请重试" : sanitized;
    }

    public static boolean isRateLimited(String message) {
        return rateLimitMessage(message) != null
                || (message != null
                        && (message.contains("额度已满")
                                || message.contains("请求过于频繁")
                                || message.contains("HTTP 429")));
    }

        static String rateLimitMessage(String message) {
        if (message == null || message.isBlank()) {
            return null;
        }
        String lower = message.toLowerCase(Locale.ROOT);
        boolean limited = lower.contains("http 429")
                || lower.contains("too many requests")
                || lower.contains("rate_limited")
                || lower.contains("rate limited")
                || lower.contains("free model capacity")
                || lower.contains("free-tier")
                || lower.contains("capacity is limited");
        if (!limited) {
            return null;
        }
        boolean freeTier = lower.contains("free_rate_limited")
                || lower.contains("free model capacity")
                || lower.contains("add credits")
                || lower.contains("free-tier");
        String url = extractUrl(message);
        StringBuilder out = new StringBuilder();
        if (freeTier) {
            out.append("当前免费模型额度已满，请稍后重试，或为该模型账号充值以提高限额。不会自动扣费，也不会自动更换模型。");
        } else {
            out.append("模型接口当前请求过于频繁，请稍后重试。不会自动更换模型。");
        }
        if (url != null) {
            out.append(" 可前往 ").append(url).append(" 查看或处理额度。");
        }
        return out.toString();
    }

    static String extractUrl(String message) {
        if (message == null || message.isBlank()) {
            return null;
        }
        String fromJson = urlFromJsonMessage(message);
        if (fromJson != null) {
            return normalizeKnownUrl(fromJson);
        }
        Matcher matcher = URL_PATTERN.matcher(message);
        if (!matcher.find()) {
            return null;
        }
        return normalizeKnownUrl(trimTrailingPunctuation(matcher.group()));
    }

    private static String urlFromJsonMessage(String raw) {
        int start = raw.indexOf('{');
        if (start < 0) {
            return null;
        }
        String json = raw.substring(start);
        Matcher object = JSON_OBJECT.matcher(json);
        if (!object.find()) {
            return firstUrl(json);
        }
        String blob = object.group();
        Matcher message = Pattern.compile("\"message\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"").matcher(blob);
        if (message.find()) {
            String value = unescapeJson(message.group(1));
            return firstUrl(value);
        }
        return firstUrl(blob);
    }

    private static String firstUrl(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        Matcher matcher = URL_PATTERN.matcher(text);
        return matcher.find() ? trimTrailingPunctuation(matcher.group()) : null;
    }

    private static String unescapeJson(String value) {
        return value.replace("\\/", "/")
                .replace("\\\"", "\"")
                .replace("\\\\", "\\");
    }

    private static String trimTrailingPunctuation(String url) {
        return url.replaceAll("[\\.,;:]+$", "");
    }

    private static String normalizeKnownUrl(String url) {
        if (url == null) {
            return null;
        }
        if (url.matches("(?i)https://www\\.orcarouter\\.ai/consol")) {
            return "https://www.orcarouter.ai/console";
        }
        return url;
    }

    static String sanitize(String message) {
        if (message == null) {
            return "";
        }
        String scrubbed = message.replaceAll("(?i)Bearer\\s+[A-Za-z0-9._\\-]+", "Bearer ***");
        scrubbed = scrubbed.replaceAll("(?i)sk-[A-Za-z0-9]{8,}", "sk-***");
        scrubbed = scrubbed.replaceAll("(?i)(api[_-]?key|token)\\s*[=:]\\s*\\S+", "$1=***");
        if (looksLikeJsonPayload(scrubbed)) {
            return "模型接口返回了无法展示的错误详情，请稍后重试，或检查项目绑定的模型。";
        }
        if (scrubbed.length() <= MAX_PLAIN_MESSAGE) {
            return scrubbed;
        }
        return truncateWithoutSplittingUrl(scrubbed, MAX_PLAIN_MESSAGE);
    }

    private static boolean looksLikeJsonPayload(String message) {
        String trimmed = message.strip();
        int brace = trimmed.indexOf('{');
        return brace >= 0 && (trimmed.contains("\"error\"") || trimmed.contains("\"code\""));
    }

    private static String truncateWithoutSplittingUrl(String text, int max) {
        Matcher matcher = URL_PATTERN.matcher(text);
        int urlStart = -1;
        int urlEnd = -1;
        while (matcher.find()) {
            urlStart = matcher.start();
            urlEnd = matcher.end();
        }
        if (urlStart >= 0 && urlStart < max && urlEnd > max) {
            return text.substring(0, Math.min(text.length(), urlEnd));
        }
        String cut = text.substring(0, max);
        int space = cut.lastIndexOf(' ');
        if (space >= max / 2) {
            cut = cut.substring(0, space);
        }
        return cut;
    }
}
