package com.forgepilot.system.adapter;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.forgepilot.system.domain.IntegrationSecret;
import com.forgepilot.system.domain.ModelProvider;
import com.forgepilot.system.model.UpstreamWireApi;
import com.forgepilot.system.persistence.IntegrationSecretMapper;
import com.forgepilot.system.persistence.ModelProviderMapper;
import com.forgepilot.system.port.ModelProviderPort;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public class HttpModelProvider implements ModelProviderPort {

    private static final Logger log = LoggerFactory.getLogger(HttpModelProvider.class);

    /** 原型 HTML 等长输出会先消耗大量 reasoning tokens，8192 很容易被用尽。 */
    static final int DEFAULT_MAX_OUTPUT_TOKENS = 32768;

    /** 完整原型在 32k 限额下实测约 150 秒；冷启动可能更长，90 秒会把已生成完的结果切断。 */
    static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(300);

    private final ModelProviderMapper modelProviderMapper;
    private final IntegrationSecretMapper integrationSecretMapper;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    @Autowired
    public HttpModelProvider(
            ModelProviderMapper modelProviderMapper,
            IntegrationSecretMapper integrationSecretMapper,
            ObjectMapper objectMapper) {
        this(modelProviderMapper, integrationSecretMapper, objectMapper, defaultHttpClient());
    }

    HttpModelProvider(
            ModelProviderMapper modelProviderMapper,
            IntegrationSecretMapper integrationSecretMapper,
            ObjectMapper objectMapper,
            HttpClient httpClient) {
        this.modelProviderMapper = modelProviderMapper;
        this.integrationSecretMapper = integrationSecretMapper;
        this.objectMapper = objectMapper;
        this.httpClient = httpClient;
    }

    private static HttpClient defaultHttpClient() {
        return HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(10))
                .build();
    }

    @Override
    public ModelProviderView get(String providerId) {
        ModelProvider provider = modelProviderMapper.selectById(providerId);
        if (provider == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "模型 Provider 不存在");
        }
        return new ModelProviderView(
                provider.getId(),
                provider.getName(),
                provider.getProviderType(),
                provider.getBaseUrl(),
                provider.getUpstreamWireApi(),
                provider.getTranslationGateway() != null && !provider.getTranslationGateway().isBlank(),
                Boolean.TRUE.equals(provider.getEnabled()),
                false);
    }

    @Override
    public String complete(PlatformModelRequest request) {
        if (request == null || request.providerId() == null || request.providerId().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "未配置模型 Provider，无法生成");
        }
        ModelProvider provider = modelProviderMapper.selectById(request.providerId());
        if (provider == null || !Boolean.TRUE.equals(provider.getEnabled())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "模型 Provider 不可用，无法生成");
        }
        if (provider.getSecretId() == null || provider.getSecretId().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "未配置 API Key，无法生成");
        }
        IntegrationSecret secret = integrationSecretMapper.selectById(provider.getSecretId());
        if (secret == null || secret.getCiphertext() == null || secret.getCiphertext().length == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "未配置 API Key，无法生成");
        }
        String apiKey = normalizeApiKey(new String(secret.getCiphertext(), StandardCharsets.UTF_8));
        if (apiKey.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "未配置 API Key，无法生成");
        }
        String modelId = request.modelId();
        if (modelId == null || modelId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "未配置模型，无法生成");
        }
        if (request.prompt() == null || request.prompt().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "生成提示不能为空");
        }
        UpstreamWireApi wire = UpstreamWireApi.parse(provider.getUpstreamWireApi());
        try {
            return call(provider, wire, modelId, request.prompt(), apiKey, request.conversationKey());
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY, UpstreamCallErrors.modelCallFailed(provider.getBaseUrl(), ex));
        }
    }

    private String call(
            ModelProvider provider,
            UpstreamWireApi wire,
            String modelId,
            String prompt,
            String apiKey,
            String conversationKey)
            throws Exception {
        String baseUrl = provider.getBaseUrl();
        String root = baseUrl == null ? "" : baseUrl.replaceAll("/+$", "");
        if (root.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "模型 Provider 未配置接口地址");
        }
        String path;
        Map<String, Object> body;
        if (wire == UpstreamWireApi.RESPONSES) {
            path = root + "/responses";
            Map<String, Object> responses = new LinkedHashMap<>();
            responses.put("model", modelId);
            responses.put("input", prompt);
            responses.put("max_output_tokens", DEFAULT_MAX_OUTPUT_TOKENS);
            body = responses;
        } else {
            path = root + "/chat/completions";
            Map<String, Object> chat = new LinkedHashMap<>();
            chat.put("model", modelId);
            chat.put("messages", List.of(Map.of("role", "user", "content", prompt)));
            chat.put("temperature", 0.3);
            chat.put("max_tokens", DEFAULT_MAX_OUTPUT_TOKENS);
            body = chat;
        }
        String scope = conversationScope(conversationKey, provider.getId(), modelId);
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(path))
                .header("Authorization", "Bearer " + apiKey)
                .header("Content-Type", "application/json")
                .timeout(REQUEST_TIMEOUT)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)));
        UpstreamRequestHeaders.apply(builder, provider.getBaseUrl(), provider.getProviderType(), scope);
        HttpRequest httpRequest = builder.build();
        HttpResponse<String> response = httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofString());
        String payload = response.body() == null ? "" : response.body();
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            String detail = truncate(strip(payload, apiKey));
            log.warn(
                    "模型接口失败 target={} http={} detail={}",
                    UpstreamCallErrors.describeTarget(root),
                    response.statusCode(),
                    detail);
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY, "模型接口返回 HTTP " + response.statusCode() + "：" + detail);
        }
        String text = extractText(payload);
        if (text == null || text.isBlank()) {
            String shape = summarizeShape(payload, apiKey);
            log.warn("模型接口没有返回可用文本 target={} {}", UpstreamCallErrors.describeTarget(root), shape);
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "模型接口没有返回可用文本" + shape);
        }
        return text.trim();
    }

    static String extractText(String payload) throws Exception {
        if (payload == null || payload.isBlank()) {
            return "";
        }
        ObjectMapper mapper = new ObjectMapper();
        JsonNode root = mapper.readTree(payload);
        String outputText = textOf(root.get("output_text"));
        if (!outputText.isBlank()) {
            return outputText;
        }
        JsonNode choices = root.path("choices");
        if (choices.isArray() && !choices.isEmpty()) {
            JsonNode first = choices.get(0);
            JsonNode message = first.path("message");
            String fromMessage = textOf(message.get("content"));
            if (fromMessage.isBlank()) {
                fromMessage = textOf(message.get("text"));
            }
            if (fromMessage.isBlank()) {
                // OpenCode Go / DeepSeek V4 偶发把最终答复放到 reasoning_content，content 为空。
                fromMessage = firstNonBlank(
                        textOf(message.get("reasoning_content")),
                        textOf(message.get("reasoning")),
                        textOf(first.get("reasoning_content")),
                        textOf(first.get("reasoning")));
            }
            if (!fromMessage.isBlank()) {
                return fromMessage;
            }
            String fromChoice = textOf(first.get("text"));
            if (!fromChoice.isBlank()) {
                return fromChoice;
            }
        }
        String fromOutput = textFromOutput(root.path("output"));
        if (!fromOutput.isBlank()) {
            return fromOutput;
        }
        return "";
    }

    private static String textFromOutput(JsonNode output) {
        if (output == null || output.isMissingNode() || output.isNull()) {
            return "";
        }
        if (!output.isArray()) {
            return textOf(output);
        }
        StringBuilder text = new StringBuilder();
        for (JsonNode item : output) {
            String piece = textOf(item.get("content"));
            if (piece.isBlank()) {
                piece = textOf(item.get("text"));
            }
            if (!piece.isBlank()) {
                if (!text.isEmpty()) {
                    text.append("\n");
                }
                text.append(piece);
            }
        }
        return text.toString();
    }

    private static String textOf(JsonNode node) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return "";
        }
        if (node.isTextual()) {
            return node.asText("");
        }
        if (node.isNumber() || node.isBoolean()) {
            return node.asText("");
        }
        if (node.isArray()) {
            StringBuilder text = new StringBuilder();
            for (JsonNode part : node) {
                String piece = part.isTextual() ? part.asText("") : textOf(part.get("text"));
                if (piece.isBlank() && part.has("output_text")) {
                    piece = textOf(part.get("output_text"));
                }
                if (piece.isBlank() && part.has("content")) {
                    piece = textOf(part.get("content"));
                }
                if (!piece.isBlank()) {
                    if (!text.isEmpty()) {
                        text.append("\n");
                    }
                    text.append(piece);
                }
            }
            return text.toString();
        }
        if (node.isObject()) {
            if (node.has("text")) {
                return textOf(node.get("text"));
            }
            if (node.has("output_text")) {
                return textOf(node.get("output_text"));
            }
            if (node.has("content")) {
                return textOf(node.get("content"));
            }
        }
        return "";
    }

    static String conversationScope(String conversationKey, String providerId, String modelId) {
        if (conversationKey != null && !conversationKey.isBlank()) {
            return conversationKey.strip();
        }
        String provider = providerId == null || providerId.isBlank() ? "unknown" : providerId.strip();
        String model = modelId == null || modelId.isBlank() ? "unknown" : modelId.strip();
        return "provider:" + provider + ":" + model;
    }

    public static String normalizeApiKey(String apiKey) {
        if (apiKey == null) {
            return "";
        }
        String trimmed = apiKey.strip();
        if (!trimmed.isEmpty() && trimmed.charAt(0) == '\uFEFF') {
            trimmed = trimmed.substring(1).strip();
        }
        return trimmed;
    }

    static String summarizeShape(String payload, String apiKey) {
        String sanitized = truncate(strip(payload, apiKey));
        if (sanitized == null || sanitized.isBlank()) {
            return "（响应为空）";
        }
        try {
            JsonNode root = new ObjectMapper().readTree(payload);
            StringBuilder shape = new StringBuilder("（");
            if (root.has("status")) {
                shape.append("status=").append(root.get("status").asText("")).append(" ");
            }
            if (root.has("error")) {
                shape.append("error=").append(truncate(strip(root.get("error").toString(), apiKey))).append(" ");
            }
            var names = root.fieldNames();
            shape.append("keys=");
            boolean first = true;
            while (names.hasNext()) {
                if (!first) {
                    shape.append(",");
                }
                shape.append(names.next());
                first = false;
            }
            appendChoiceShape(shape, root.path("choices"));
            appendUsageShape(shape, root.get("usage"));
            shape.append("）");
            return shape.toString();
        } catch (Exception ex) {
            return "（响应无法解析为 JSON：" + sanitized + "）";
        }
    }

    private static String firstNonBlank(String... values) {
        if (values == null) {
            return "";
        }
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return "";
    }

    private static void appendChoiceShape(StringBuilder shape, JsonNode choices) {
        if (shape == null || choices == null || !choices.isArray() || choices.isEmpty()) {
            return;
        }
        JsonNode first = choices.get(0);
        if (first == null || !first.isObject()) {
            return;
        }
        String finish = textOf(first.get("finish_reason"));
        if (finish.isBlank()) {
            finish = textOf(first.get("finishReason"));
        }
        if (!finish.isBlank()) {
            shape.append(" finish_reason=").append(finish);
        }
        JsonNode message = first.get("message");
        if (message != null && message.isObject()) {
            shape.append(" message_keys=").append(joinFieldNames(message));
            appendTextFieldLength(shape, "content", message.get("content"));
            appendTextFieldLength(shape, "reasoning_content", message.get("reasoning_content"));
            appendTextFieldLength(shape, "reasoning", message.get("reasoning"));
        } else {
            appendTextFieldLength(shape, "content", first.get("text"));
        }
    }

    private static void appendUsageShape(StringBuilder shape, JsonNode usage) {
        if (shape == null || usage == null || !usage.isObject()) {
            return;
        }
        if (usage.has("completion_tokens")) {
            shape.append(" completion_tokens=").append(usage.get("completion_tokens").asInt());
        }
        JsonNode details = usage.get("completion_tokens_details");
        if (details != null && details.has("reasoning_tokens")) {
            shape.append(" reasoning_tokens=").append(details.get("reasoning_tokens").asInt());
        }
    }

    private static String joinFieldNames(JsonNode node) {
        if (node == null || !node.isObject()) {
            return "";
        }
        StringBuilder names = new StringBuilder();
        var fields = node.fieldNames();
        while (fields.hasNext()) {
            if (!names.isEmpty()) {
                names.append(",");
            }
            names.append(fields.next());
        }
        return names.toString();
    }

    private static void appendTextFieldLength(StringBuilder shape, String name, JsonNode node) {
        if (shape == null || name == null || node == null || node.isMissingNode()) {
            return;
        }
        if (node.isNull()) {
            shape.append(" ").append(name).append("=null");
            return;
        }
        if (node.isTextual()) {
            shape.append(" ").append(name).append("_len=").append(node.asText("").length());
            return;
        }
        if (node.isArray() || node.isObject()) {
            shape.append(" ").append(name).append("_type=").append(node.getNodeType().name().toLowerCase(Locale.ROOT));
        }
    }

    private static String strip(String body, String apiKey) {
        if (apiKey == null || apiKey.isBlank() || body == null) {
            return body == null ? "" : body;
        }
        return body.replace(apiKey, "***");
    }

    private static String truncate(String value) {
        if (value == null) {
            return "";
        }
        return value.length() <= 240 ? value : value.substring(0, 240);
    }
}
