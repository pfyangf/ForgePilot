package com.forgepilot.system.service;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 去掉模型回显的系统提示、输出格式要求和元评论，避免它们被写入可编辑草稿。
 */
public final class DraftSanitizer {

    private static final List<Pattern> LEAK_PATTERNS = List.of(
            Pattern.compile("你是\\s*ForgePilot"),
            Pattern.compile("请一律使用简体中文"),
            Pattern.compile("使用简体中文（zh-CN）"),
            Pattern.compile("我们需要回答中文简体"),
            Pattern.compile("直接给出可编辑的?草稿正文"),
            Pattern.compile("不要解释(你在做什么|过程)?"),
            Pattern.compile("不要使用\\s*Markdown\\s*代码围栏", Pattern.CASE_INSENSITIVE),
            Pattern.compile("不要\\s*markdown\\s*代码围栏", Pattern.CASE_INSENSITIVE),
            Pattern.compile("不要用\\s*markdown\\s*(代码)?围栏", Pattern.CASE_INSENSITIVE),
            Pattern.compile("不要使用日文"),
            Pattern.compile("必须将适用规约写入"),
            Pattern.compile("必须写入[「\"“]?规范与约束[」\"”]?"),
            Pattern.compile("适用规约（必须写入"),
            Pattern.compile("不要复述(本提示|输出格式|格式要求|本提示中的任何指令)"),
            Pattern.compile("只输出草稿正文"),
            Pattern.compile("不要对需求与项目是否匹配发表评论"),
            Pattern.compile("该需求可能与项目.+不(完全)?(匹配|相符|一致)"),
            Pattern.compile("需求可能与项目.+不(完全)?(匹配|相符|一致)"),
            Pattern.compile("可能与项目.+无关"),
            Pattern.compile("请保持中文"),
            Pattern.compile("保持(需求)?编号"),
            Pattern.compile("编号仍为\\s*REQ-"),
            Pattern.compile("保持\\s*REQ-"),
            Pattern.compile("不要使用 Markdown 代码围栏包裹全文"),
            Pattern.compile("不要 markdown 代码围栏包裹全文"),
            Pattern.compile("不要解释，不要 markdown", Pattern.CASE_INSENSITIVE));

    private static final Pattern OUTER_FENCE = Pattern.compile(
            "^```(?:markdown|md|text|txt|html)?\\s*\\r?\\n([\\s\\S]*?)\\r?\\n```\\s*$",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern CONVENTION_HEADING = Pattern.compile(
            "(?m)^(?:#{1,6}\\s*|(?:\\*\\*|__)?)规范与约束(?:(?:\\*\\*|__)?)\\s*$");

    private DraftSanitizer() {}

    public static String sanitize(String scene, String raw) {
        if (raw == null) {
            return null;
        }
        String text = raw.trim();
        if (text.isEmpty()) {
            return text;
        }
        text = unwrapOuterFence(text);
        text = stripPromptReplay(text);
        text = stripLeadingLeakage(text);
        text = stripOrphanLeakParagraphs(text);
        if (isRequirementScene(scene)) {
            text = stripConventionSection(text);
        }
        return text.trim();
    }

    static boolean isRequirementScene(String scene) {
        if (scene == null) {
            return false;
        }
        String key = scene.trim().toUpperCase();
        return "REQUIREMENT_ANALYSIS".equals(key) || "DEFECT_DESCRIPTION".equals(key);
    }

    private static String unwrapOuterFence(String text) {
        Matcher matcher = OUTER_FENCE.matcher(text);
        if (matcher.matches()) {
            return matcher.group(1).trim();
        }
        return text;
    }

    /**
     * 若模型把整段提示（项目/适用规约/需求编号/任务）回显在草稿开头，则丢掉提示部分。
     */
    private static String stripPromptReplay(String text) {
        String head = text.length() > 4000 ? text.substring(0, 4000) : text;
        boolean looksLikePrompt = startsWithIgnoreSpace(text, "你是") && head.contains("ForgePilot")
                || startsWithIgnoreSpace(text, "项目：") && head.contains("任务：")
                || startsWithIgnoreSpace(text, "我们需要回答") && head.contains("任务：");
        if (!looksLikePrompt) {
            return text;
        }
        int taskIdx = indexOf(text, "任务：");
        if (taskIdx >= 0 && taskIdx < 3500) {
            int end = endOfParagraph(text, taskIdx);
            String afterLabel = text.substring(taskIdx + "任务：".length(), end).strip();
            if (afterLabel.isEmpty() && end < text.length()) {
                end = endOfParagraph(text, end);
            }
            return text.substring(end).stripLeading();
        }
        return text;
    }

    private static String stripLeadingLeakage(String text) {
        String remaining = text;
        int guard = 0;
        while (!remaining.isBlank() && guard++ < 200) {
            remaining = stripLeadingWhitespace(remaining);
            if (remaining.isEmpty()) {
                break;
            }
            if (remaining.startsWith("#") && !isLeak(firstLine(remaining))) {
                break;
            }
            String segment = firstSegment(remaining);
            if (segment.isEmpty()) {
                break;
            }
            if (isLeak(segment)) {
                remaining = remaining.substring(segment.length());
                continue;
            }
            break;
        }
        return remaining.strip();
    }

    private static String stripOrphanLeakParagraphs(String text) {
        String[] parts = text.split("\\n\\s*\\n", -1);
        List<String> kept = new ArrayList<>();
        boolean started = false;
        for (String part : parts) {
            String paragraph = part.strip();
            if (!started && paragraph.isEmpty()) {
                continue;
            }
            if (isLeakParagraph(paragraph)) {
                continue;
            }
            started = true;
            kept.add(part);
        }
        return String.join("\n\n", kept).strip();
    }

    private static String stripConventionSection(String text) {
        Matcher matcher = CONVENTION_HEADING.matcher(text);
        StringBuilder out = new StringBuilder();
        int last = 0;
        while (matcher.find()) {
            out.append(text, last, matcher.start());
            int bodyStart = matcher.end();
            while (bodyStart < text.length() && (text.charAt(bodyStart) == '\n' || text.charAt(bodyStart) == '\r')) {
                bodyStart++;
            }
            int next = nextHeadingIndex(text, bodyStart, headingLevel(text, matcher.start()));
            last = next;
        }
        out.append(text, last, text.length());
        return out.toString().replaceAll("\n{3,}", "\n\n").strip();
    }

    private static int headingLevel(String text, int headingStart) {
        int i = headingStart;
        int level = 0;
        while (i < text.length() && text.charAt(i) == '#') {
            level++;
            i++;
        }
        return level == 0 ? 2 : level;
    }

    private static int nextHeadingIndex(String text, int from, int currentLevel) {
        int i = from;
        while (i < text.length()) {
            int lineStart = i;
            int level = 0;
            while (i < text.length() && text.charAt(i) == '#') {
                level++;
                i++;
            }
            if (level > 0 && level <= currentLevel && i < text.length() && Character.isWhitespace(text.charAt(i))) {
                return lineStart;
            }
            int nl = text.indexOf('\n', lineStart);
            if (nl < 0) {
                return text.length();
            }
            i = nl + 1;
        }
        return text.length();
    }

    private static boolean isLeakParagraph(String paragraph) {
        if (paragraph.isBlank()) {
            return false;
        }
        String[] lines = paragraph.split("\\R");
        int leakLines = 0;
        for (String line : lines) {
            if (line.isBlank()) {
                continue;
            }
            if (isLeak(line)) {
                leakLines++;
            }
        }
        int nonBlank = 0;
        for (String line : lines) {
            if (!line.isBlank()) {
                nonBlank++;
            }
        }
        return nonBlank > 0 && leakLines == nonBlank;
    }

    static boolean isLeak(String value) {
        if (value == null || value.isBlank()) {
            return false;
        }
        String text = value.strip();
        for (Pattern pattern : LEAK_PATTERNS) {
            if (pattern.matcher(text).find()) {
                return true;
            }
        }
        return false;
    }

    private static String firstSegment(String text) {
        int nl = indexOfAny(text, "\n");
        String firstLine = (nl < 0 ? text : text.substring(0, nl + 1));
        if (isLeak(firstLine) || firstLine.strip().length() <= 80) {
            return firstLine.isEmpty() ? text : firstLine;
        }
        int sentence = endOfSentence(text);
        if (sentence > 0) {
            return text.substring(0, sentence);
        }
        return firstLine;
    }

    private static int endOfSentence(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '。' || c == '！' || c == '？' || c == '\n') {
                return i + 1;
            }
        }
        return -1;
    }

    private static int endOfParagraph(String text, int from) {
        int nl = text.indexOf('\n', from);
        if (nl < 0) {
            return text.length();
        }
        int i = nl + 1;
        while (i < text.length() && (text.charAt(i) == ' ' || text.charAt(i) == '\t')) {
            i++;
        }
        if (i < text.length() && text.charAt(i) == '\n') {
            return i + 1;
        }
        return nl + 1;
    }

    private static String firstLine(String text) {
        int nl = indexOfAny(text, "\n");
        return nl < 0 ? text : text.substring(0, nl);
    }

    private static boolean startsWithIgnoreSpace(String text, String prefix) {
        return text.stripLeading().startsWith(prefix);
    }

    private static int indexOf(String text, String needle) {
        return text.indexOf(needle);
    }

    private static int indexOfAny(String text, String needle) {
        return text.indexOf(needle);
    }

    private static String stripLeadingWhitespace(String text) {
        int i = 0;
        while (i < text.length() && Character.isWhitespace(text.charAt(i))) {
            i++;
        }
        return i == 0 ? text : text.substring(i);
    }
}
