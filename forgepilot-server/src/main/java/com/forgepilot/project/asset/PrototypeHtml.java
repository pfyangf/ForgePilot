package com.forgepilot.project.asset;

import com.forgepilot.project.domain.AssetLibraryItem;
import com.forgepilot.project.domain.Requirement;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 原型图 HTML 的提取、本地回退稿，以及把素材库条目写进当前稿。
 */
public final class PrototypeHtml {

    public static final String PAGE = "#F5F5F7";
    public static final String SURFACE = "#FFFFFF";
    public static final String SURFACE_2 = "#FAFAFC";
    public static final String LINE = "#D2D2D7";
    public static final String INK = "#1D1D1F";
    public static final String MUTED = "#6E6E73";
    public static final String ACCENT = "#007AFF";
    public static final String LINK = "#0071E3";
    public static final String HOVER = "#0A84FF";

    private static final Pattern FENCE = Pattern.compile("(?s)```(?:html|HTML|htm)?\\s*(.*?)```");
    private static final Pattern HTML_DOC = Pattern.compile("(?is)(<!DOCTYPE html\\b.*</html>)|(<html\\b.*</html>)");

    private PrototypeHtml() {}

    public static String extractHtml(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String text = raw.trim();
        Matcher fence = FENCE.matcher(text);
        if (fence.find()) {
            String inner = fence.group(1).trim();
            if (looksLikeHtml(inner)) {
                return inner;
            }
        }
        Matcher doc = HTML_DOC.matcher(text);
        if (doc.find()) {
            String found = doc.group(1) != null ? doc.group(1) : doc.group(2);
            return found.trim();
        }
        return looksLikeHtml(text) ? text : null;
    }

    public static boolean looksLikeHtml(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        String lower = text.stripLeading().toLowerCase(Locale.ROOT);
        return lower.startsWith("<!doctype html")
                || lower.startsWith("<html")
                || lower.contains("<body")
                || (lower.startsWith("<div") && lower.contains("</div>"));
    }

    public static List<PageRef> listPages(String html) {
        List<PageRef> pages = new ArrayList<>();
        if (html == null) {
            return pages;
        }
        Matcher m = Pattern.compile("(?is)<(?:section|article|div)[^>]*(id|data-page)=[\"']([^\"']+)[\"'][^>]*>").matcher(html);
        int index = 1;
        while (m.find()) {
            String id = m.group(2);
            String slice = html.substring(m.start(), Math.min(html.length(), m.start() + 400));
            Matcher title = Pattern.compile("(?is)<h[1-3][^>]*>(.*?)</h[1-3]>").matcher(slice);
            String label = title.find() ? title.group(1).replaceAll("<[^>]+>", "").trim() : id;
            pages.add(new PageRef(id, label.isBlank() ? "第" + index + "页" : label));
            index++;
        }
        if (pages.isEmpty()) {
            pages.add(new PageRef("main", "主页面"));
        }
        return pages;
    }

    public static String fallback(Requirement requirement, List<AssetLibraryItem> assets, String failureReason) {
        String title = requirement == null || isBlank(requirement.getTitle()) ? "未命名需求" : requirement.getTitle().trim();
        String spec = requirement == null ? "" : nullToEmpty(requirement.getDescription()).trim();
        String accent = colorOf(assets, "品牌蓝", ACCENT);
        String page = colorOf(assets, "白", PAGE);
        String mark = firstMarkup(assets, "MARK");
        String iconInput = firstMarkup(assets, "ICON", "输入");
        String iconTable = firstMarkup(assets, "ICON", "表格");
        String button = firstContent(assets, "COMPONENT", "主键按钮");
        String input = firstContent(assets, "COMPONENT", "输入框");
        String table = firstContent(assets, "COMPONENT", "乘法表样式");
        if (isBlank(button)) {
            button = "<button type=\"button\" class=\"btn-primary\" id=\"run\">生成</button>";
        } else if (!button.contains("id=")) {
            button = button.replaceFirst("(?i)<button", "<button id=\"run\"");
        }
        if (isBlank(input)) {
            input = "<input id=\"value\" type=\"number\" min=\"1\" max=\"20\" value=\"9\" class=\"fp-input\" />";
        } else if (!input.contains("id=")) {
            input = input.replaceFirst("(?i)<input", "<input id=\"value\"");
        }
        if (isBlank(table)) {
            table = "<table class=\"mul\" id=\"grid\"></table>";
        } else if (!table.contains("id=")) {
            table = table.replaceFirst("(?i)<table", "<table id=\"grid\"");
        }
        String banner = "";
        if (!isBlank(failureReason)) {
            banner = "<div class=\"banner\">这是本地整理的可点击草稿，因为模型未能生成："
                    + escape(failureReason.trim())
                    + "。请审阅或继续用对话修改，不要把它当成模型成品。</div>";
        } else {
            banner = "<div class=\"banner muted\">这是本地整理的可点击草稿，请审阅后确认或继续修改。</div>";
        }
        String escapedSpec = isBlank(spec) ? "请根据需求说明补充交互。" : escape(spec);
        return """
<!DOCTYPE html>
<html lang="zh-CN">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1" />
  <title>%s</title>
  <style>
    :root {
      --fp-page: %s;
      --fp-surface: %s;
      --fp-surface-2: %s;
      --fp-line: %s;
      --fp-ink: %s;
      --fp-muted: %s;
      --fp-accent: %s;
      --fp-link: %s;
      --fp-hover: %s;
    }
    * { box-sizing: border-box; }
    body {
      margin: 0;
      font-family: "PingFang SC", "Hiragino Sans GB", "Microsoft YaHei", system-ui, sans-serif;
      background: var(--fp-page);
      color: var(--fp-ink);
    }
    header {
      display: flex;
      align-items: center;
      gap: 12px;
      padding: 16px 24px;
      background: var(--fp-surface);
      border-bottom: 1px solid var(--fp-line);
    }
    header .mark { width: 28px; height: 28px; }
    header .mark svg, header .mark img { width: 28px; height: 28px; display: block; }
    h1 { font-size: 18px; margin: 0; font-weight: 650; }
    p.lead { margin: 0; color: var(--fp-muted); font-size: 13px; }
    main { max-width: 880px; margin: 24px auto; padding: 0 20px 40px; }
    .banner { background: #FFF4E5; color: #8A5A00; border: 1px solid #F5D6A6; border-radius: 10px; padding: 10px 14px; margin-bottom: 16px; font-size: 13px; }
    .banner.muted { background: #EEF6FF; color: #3A5A80; border-color: #C7DEFF; }
    .card { background: var(--fp-surface); border: 1px solid var(--fp-line); border-radius: 14px; padding: 20px; }
    .toolbar { display: flex; flex-wrap: wrap; gap: 10px; align-items: center; margin: 16px 0; }
    .fp-input, input, button { font: inherit; }
    .btn-primary, #run {
      height: 36px; padding: 0 16px; border: 0; border-radius: 8px;
      background: var(--fp-accent); color: #fff; font-weight: 650; cursor: pointer;
    }
    .btn-primary:hover, #run:hover { background: var(--fp-hover); }
    a { color: var(--fp-link); }
    table.mul { border-collapse: separate; border-spacing: 0; border: 1px solid var(--fp-line); border-radius: 10px; overflow: hidden; background: var(--fp-surface); }
    table.mul th { background: var(--fp-accent); color: #fff; width: 42px; height: 34px; font-weight: 650; }
    table.mul td { text-align: center; width: 42px; height: 34px; border-top: 1px solid var(--fp-line); border-left: 1px solid var(--fp-line); }
    table.mul td.diag { background: rgba(0,122,255,0.10); color: var(--fp-link); font-weight: 650; }
    .hint { color: var(--fp-muted); font-size: 13px; }
    .spec { white-space: pre-wrap; color: var(--fp-muted); font-size: 13px; margin-top: 8px; }
  </style>
</head>
<body>
  <header>
    <div class="mark" id="fp-brand">%s</div>
    <div>
      <h1>%s</h1>
      <p class="lead">可点击原型 · 不会编造仓库或分支名</p>
    </div>
  </header>
  <main id="main" data-page="main">
    %s
    <section class="card">
      <div style="display:flex;gap:8px;align-items:center">%s<strong>输入</strong></div>
      <p class="spec">%s</p>
      <div class="toolbar">
        %s
        %s
      </div>
      <div id="fp-library-slot">%s %s</div>
      <p class="hint" id="status">输入一个正整数后点生成，查看对应结果。</p>
    </section>
  </main>
  <script>
    (function () {
      var input = document.getElementById('value');
      var run = document.getElementById('run');
      var grid = document.getElementById('grid');
      var status = document.getElementById('status');
      function render() {
        var n = input ? parseInt(input.value, 10) : NaN;
        if (!grid) return;
        if (!n || n < 1 || n > 20) {
          if (status) status.textContent = '请输入 1 到 20 的整数。';
          return;
        }
        var html = '<thead><tr><th>×</th>';
        for (var c = 1; c <= n; c++) html += '<th>' + c + '</th>';
        html += '</tr></thead><tbody>';
        for (var r = 1; r <= n; r++) {
          html += '<tr><th>' + r + '</th>';
          for (var c = 1; c <= n; c++) {
            html += '<td' + (r === c ? ' class="diag"' : '') + '>' + (r * c) + '</td>';
          }
          html += '</tr>';
        }
        grid.innerHTML = html;
        if (status) status.textContent = '已生成 1 到 ' + n + ' 的乘法表。';
      }
      if (run) run.addEventListener('click', render);
      if (input) input.addEventListener('keydown', function (e) { if (e.key === 'Enter') render(); });
      render();
    })();
  </script>
</body>
</html>
""".formatted(
                escape(title),
                page,
                SURFACE,
                SURFACE_2,
                LINE,
                INK,
                MUTED,
                accent,
                LINK,
                HOVER,
                isBlank(mark) ? "<span style=\"display:block;width:28px;height:28px;border-radius:8px;background:var(--fp-accent);color:#fff;text-align:center;line-height:28px;font-size:11px;font-weight:700\">FP</span>" : mark,
                escape(title),
                banner,
                isBlank(iconInput) ? "" : iconInput,
                escapedSpec,
                input,
                button,
                isBlank(iconTable) ? "" : iconTable,
                table);
    }

    public static ApplyResult applyAsset(String html, AssetLibraryItem item) {
        if (isBlank(html) || item == null) {
            return ApplyResult.unapplied("当前还没有可写入的原型稿");
        }
        String kind = item.getKind() == null ? "" : item.getKind().toUpperCase(Locale.ROOT);
        String name = nullToEmpty(item.getName());
        return switch (kind) {
            case "COLOR" -> applyColor(html, item);
            case "COMPONENT" -> applyComponent(html, item);
            case "ICON", "MARK", "ILLUSTRATION", "IMAGE" -> applyGraphic(html, item);
            default -> ApplyResult.unapplied("还不支持把「" + name + "」这类素材自动写入原型");
        };
    }

    private static ApplyResult applyColor(String html, AssetLibraryItem item) {
        String color = nullToEmpty(item.getContent()).trim();
        if (!color.matches("#[0-9A-Fa-f]{3,8}")) {
            return ApplyResult.unapplied("色板「" + item.getName() + "」没有可用的色值");
        }
        String next = html;
        if (color.equalsIgnoreCase("#FFFFFF") || (item.getName() != null && item.getName().contains("白"))) {
            next = upsertCssVar(next, "--fp-page", PAGE.equalsIgnoreCase(color) ? PAGE : color);
            next = upsertCssVar(next, "--fp-surface", color.equalsIgnoreCase("#FFFFFF") ? "#FFFFFF" : color);
            return ApplyResult.applied(next, "已把页面背景设为「" + item.getName() + "」" + color);
        }
        next = upsertCssVar(next, "--fp-accent", color);
        next = upsertCssVar(next, "--fp-link", color);
        next = next.replaceAll("(?i)#007AFF", color);
        return ApplyResult.applied(next, "已把品牌强调色设为「" + item.getName() + "」" + color);
    }

    private static ApplyResult applyComponent(String html, AssetLibraryItem item) {
        String snippet = nullToEmpty(item.getContent()).trim();
        if (snippet.isEmpty()) {
            return ApplyResult.unapplied("组件「" + item.getName() + "」没有可插入的标记");
        }
        String next = html;
        if (item.getName() != null && item.getName().contains("乘法表") && next.contains("id=\"grid\"")) {
            next = next.replaceFirst("(?is)<table[^>]*id=\"grid\"[\\s\\S]*?</table>", snippet);
            if (!next.contains("id=\"grid\"") && next.contains("<table")) {
                next = next.replaceFirst("(?i)<table", "<table id=\"grid\"");
            }
            return ApplyResult.applied(next, "已用素材库中的「" + item.getName() + "」更新表格");
        }
        if (next.contains("id=\"fp-library-slot\"")) {
            next = next.replaceFirst(
                    "(?is)(<div[^>]*id=\"fp-library-slot\"[^>]*>)([\\s\\S]*?)(</div>)",
                    "$1$2\n" + Matcher.quoteReplacement(snippet) + "$3");
            return ApplyResult.applied(next, "已把「" + item.getName() + "」插入原型");
        }
        if (next.contains("</main>")) {
            next = next.replace("</main>", "<div id=\"fp-library-slot\">" + snippet + "</div></main>");
            return ApplyResult.applied(next, "已把「" + item.getName() + "」插入原型");
        }
        if (next.contains("</body>")) {
            next = next.replace("</body>", snippet + "</body>");
            return ApplyResult.applied(next, "已把「" + item.getName() + "」插入原型");
        }
        return ApplyResult.unapplied("当前原型结构不方便自动插入「" + item.getName() + "」，请改用直接编辑");
    }

    private static ApplyResult applyGraphic(String html, AssetLibraryItem item) {
        String markup = graphicMarkup(item);
        if (isBlank(markup)) {
            return ApplyResult.unapplied("素材「" + item.getName() + "」没有可预览的内容，无法插入");
        }
        String next = html;
        if ("MARK".equalsIgnoreCase(item.getKind()) && next.contains("id=\"fp-brand\"")) {
            next = next.replaceFirst("(?is)(<div[^>]*id=\"fp-brand\"[^>]*>)([\\s\\S]*?)(</div>)", "$1" + Matcher.quoteReplacement(markup) + "$3");
            return ApplyResult.applied(next, "已把产品标识换成「" + item.getName() + "」");
        }
        if (next.contains("id=\"fp-library-slot\"")) {
            next = next.replaceFirst(
                    "(?is)(<div[^>]*id=\"fp-library-slot\"[^>]*>)([\\s\\S]*?)(</div>)",
                    "$1$2\n" + Matcher.quoteReplacement(markup) + "$3");
            return ApplyResult.applied(next, "已把「" + item.getName() + "」插入原型");
        }
        if (next.contains("</main>")) {
            next = next.replace("</main>", "<div id=\"fp-library-slot\">" + markup + "</div></main>");
            return ApplyResult.applied(next, "已把「" + item.getName() + "」插入原型");
        }
        return ApplyResult.unapplied("当前原型结构不方便自动插入「" + item.getName() + "」");
    }

    public static String graphicMarkup(AssetLibraryItem item) {
        if (item == null) {
            return "";
        }
        String mime = nullToEmpty(item.getMimeType());
        String content = item.getContent();
        if (!isBlank(content) && (mime.contains("svg") || content.stripLeading().startsWith("<svg"))) {
            return content;
        }
        String dataUri = dataUri(item);
        if (!isBlank(dataUri)) {
            return "<img alt=\"" + escape(nullToEmpty(item.getName())) + "\" src=\"" + dataUri + "\" style=\"max-width:160px;max-height:90px\" />";
        }
        return "";
    }

    public static String dataUri(AssetLibraryItem item) {
        if (item == null) {
            return null;
        }
        String mime = isBlank(item.getMimeType()) ? "application/octet-stream" : item.getMimeType();
        if (!isBlank(item.getContent()) && mime.contains("svg")) {
            return "data:image/svg+xml;base64,"
                    + Base64.getEncoder().encodeToString(item.getContent().getBytes(StandardCharsets.UTF_8));
        }
        if (!isBlank(item.getContent()) && item.getContent().startsWith("data:")) {
            return item.getContent();
        }
        if (item.getBinaryContent() != null && item.getBinaryContent().length > 0) {
            return "data:" + mime + ";base64," + Base64.getEncoder().encodeToString(item.getBinaryContent());
        }
        return null;
    }

    public static String libraryDigest(List<AssetLibraryItem> assets) {
        if (assets == null || assets.isEmpty()) {
            return "素材库当前没有可用条目。请使用苹果科技白+蓝令牌。";
        }
        StringBuilder out = new StringBuilder("请优先使用以下素材库资源（不要编造库中没有的品牌资产，不要编造仓库或分支名）：\n");
        for (AssetLibraryItem item : assets) {
            out.append("- [")
                    .append(nullToEmpty(item.getKind()))
                    .append("] ")
                    .append(nullToEmpty(item.getName()));
            if (!isBlank(item.getDescription())) {
                out.append("：").append(item.getDescription().trim());
            }
            if ("COLOR".equalsIgnoreCase(item.getKind()) && !isBlank(item.getContent())) {
                out.append(" ").append(item.getContent().trim());
            }
            if ("COMPONENT".equalsIgnoreCase(item.getKind()) && !isBlank(item.getContent())) {
                String snippet = item.getContent().trim();
                if (snippet.length() > 280) {
                    snippet = snippet.substring(0, 280) + "…";
                }
                out.append(" 标记：").append(snippet);
            }
            out.append("\n");
        }
        return out.toString();
    }

    private static String upsertCssVar(String html, String name, String value) {
        Pattern present = Pattern.compile(Pattern.quote(name) + "\\s*:\\s*[^;]+;");
        if (present.matcher(html).find()) {
            return present.matcher(html).replaceAll(name + ": " + value + ";");
        }
        if (html.contains(":root")) {
            return html.replaceFirst("(?is):root\\s*\\{", ":root { " + name + ": " + value + ";");
        }
        if (html.contains("</head>")) {
            return html.replace("</head>", "<style>:root{" + name + ":" + value + ";}</style></head>");
        }
        return html;
    }

    private static String colorOf(List<AssetLibraryItem> assets, String namePart, String fallback) {
        if (assets == null) {
            return fallback;
        }
        for (AssetLibraryItem item : assets) {
            if ("COLOR".equalsIgnoreCase(item.getKind())
                    && item.getName() != null
                    && item.getName().contains(namePart)
                    && !isBlank(item.getContent())
                    && item.getContent().trim().matches("#[0-9A-Fa-f]{3,8}")) {
                return item.getContent().trim();
            }
        }
        return fallback;
    }

    private static String firstMarkup(List<AssetLibraryItem> assets, String kind) {
        return firstMarkup(assets, kind, null);
    }

    private static String firstMarkup(List<AssetLibraryItem> assets, String kind, String namePart) {
        AssetLibraryItem item = first(assets, kind, namePart);
        return item == null ? "" : graphicMarkup(item);
    }

    private static String firstContent(List<AssetLibraryItem> assets, String kind, String namePart) {
        AssetLibraryItem item = first(assets, kind, namePart);
        return item == null ? "" : nullToEmpty(item.getContent());
    }

    private static AssetLibraryItem first(List<AssetLibraryItem> assets, String kind, String namePart) {
        if (assets == null) {
            return null;
        }
        for (AssetLibraryItem item : assets) {
            if (kind.equalsIgnoreCase(item.getKind())
                    && (namePart == null || (item.getName() != null && item.getName().contains(namePart)))) {
                return item;
            }
        }
        return null;
    }

    private static String escape(String value) {
        return nullToEmpty(value)
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    public record PageRef(String id, String label) {}

    public record ApplyResult(boolean applied, String html, String message) {
        static ApplyResult applied(String html, String message) {
            return new ApplyResult(true, html, message);
        }

        static ApplyResult unapplied(String message) {
            return new ApplyResult(false, null, message);
        }
    }
}
