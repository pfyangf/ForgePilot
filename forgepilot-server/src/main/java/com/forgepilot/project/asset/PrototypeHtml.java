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
    private static final Pattern SCRIPT_BLOCK = Pattern.compile("(?is)<script\\b[^>]*>(.*?)</script>");
    private static final Pattern BOARD_CONTAINER =
            Pattern.compile("(?is)(<div\\b[^>]*\\bid\\s*=\\s*[\"']board[\"'][^>]*>)(.*?)(</div>)");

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

    /**
     * 模型若只输出了需求说明、规则正文或「...board...」一类占位，应拒绝并改用本地可点击草稿。
     */
    public static boolean shouldRejectAsNonUi(String html) {
        return shouldRejectAsNonUi(html, null);
    }

    /** 结合需求类型判断：棋盘类必须有真实格子，不能只靠空的 board 容器或说明文字过关。 */
    public static boolean shouldRejectAsNonUi(String html, Requirement requirement) {
        if (isBlank(html) || !looksLikeHtml(html)) {
            return true;
        }
        String markup = stripNonVisual(html);
        String lower = markup.toLowerCase(Locale.ROOT);
        if (containsUiPlaceholder(markup, lower)) {
            return true;
        }
        if (isBoardGame(requirement)) {
            return !hasPlayableBoard(markup, lower, requirement);
        }
        return !hasInteractiveSurface(markup, lower);
    }

    public static boolean isUsable(String html, Requirement requirement) {
        return !shouldRejectAsNonUi(html, requirement);
    }

    /**
     * 部分模型把 15×15 格子写在脚本里，静态 HTML 只留空的 {@code #board}。
     * 画布不运行脚本，质量校验会把它当成空白棋盘。若脚本确实在生成格子，则把格子写进 DOM。
     */
    public static String materializePlayableBoard(String html, Requirement requirement) {
        if (isBlank(html) || !isBoardGame(requirement)) {
            return html;
        }
        String markup = stripNonVisual(html);
        String lower = markup.toLowerCase(Locale.ROOT);
        if (containsUiPlaceholder(markup, lower) || hasPlayableBoard(markup, lower, requirement)) {
            return html;
        }
        if (!scriptBuildsGrid(html)) {
            return html;
        }
        Matcher board = BOARD_CONTAINER.matcher(html);
        if (!board.find()) {
            return html;
        }
        String inner = board.group(2);
        if (hasPlayableBoard(inner, inner.toLowerCase(Locale.ROOT), requirement)) {
            return html;
        }
        String cells = boardCells(detectBoardSize(html, requirement));
        return html.substring(0, board.start(2)) + cells + html.substring(board.end(2));
    }

    public static boolean isBoardGame(Requirement requirement) {
        return containsAny(requirementText(requirement), "五子棋", "围棋", "黑白棋", "井字棋", "棋盘", "gomoku", "gobang", "tic-tac-toe", "tictactoe");
    }

    public static boolean isMultiplicationTable(Requirement requirement) {
        return containsAny(requirementText(requirement), "乘法表");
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
        if (isBoardGame(requirement)) {
            return boardFallback(requirement, assets, failureReason);
        }
        if (isMultiplicationTable(requirement)) {
            return multiplicationFallback(requirement, assets, failureReason);
        }
        return genericFallback(requirement, assets, failureReason);
    }

    private static String multiplicationFallback(Requirement requirement, List<AssetLibraryItem> assets, String failureReason) {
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

    private static String boardFallback(Requirement requirement, List<AssetLibraryItem> assets, String failureReason) {
        String title = requirement == null || isBlank(requirement.getTitle()) ? "未命名需求" : requirement.getTitle().trim();
        String accent = colorOf(assets, "品牌蓝", ACCENT);
        String page = colorOf(assets, "白", PAGE);
        String mark = firstMarkup(assets, "MARK");
        return wrapShell(
                title,
                page,
                accent,
                mark,
                banner(failureReason),
                boardMain(title),
                boardScript());
    }

    private static String genericFallback(Requirement requirement, List<AssetLibraryItem> assets, String failureReason) {
        String title = requirement == null || isBlank(requirement.getTitle()) ? "未命名需求" : requirement.getTitle().trim();
        String accent = colorOf(assets, "品牌蓝", ACCENT);
        String page = colorOf(assets, "白", PAGE);
        String mark = firstMarkup(assets, "MARK");
        String lead = shortLead(requirement);
        String main = """
    <section class="card" id="workspace" data-page="main">
      <h2 style="margin:0 0 8px;font-size:18px;">%s</h2>
      <p class="hint">%s</p>
      <div class="toolbar">
        <input id="value" class="fp-input" type="text" placeholder="输入内容" />
        <button type="button" class="btn-primary" id="run">开始</button>
        <button type="button" class="btn-ghost" id="reset">重置</button>
      </div>
      <div id="result" class="result">还没有结果。输入后点「开始」查看。</div>
    </section>
""".formatted(escape(title), escape(lead));
        String script = """
    (function () {
      var input = document.getElementById('value');
      var run = document.getElementById('run');
      var reset = document.getElementById('reset');
      var result = document.getElementById('result');
      function show(text) {
        if (result) result.textContent = text;
      }
      if (run) run.addEventListener('click', function () {
        var value = input ? String(input.value || '').trim() : '';
        show(value ? '已记录：' + value : '请先输入内容。');
      });
      if (reset) reset.addEventListener('click', function () {
        if (input) input.value = '';
        show('已重置，可以重新输入。');
      });
      if (input) input.addEventListener('keydown', function (e) {
        if (e.key === 'Enter' && run) run.click();
      });
    })();
""";
        return wrapShell(title, page, accent, mark, banner(failureReason), main, script);
    }

    private static String boardMain(String title) {
        StringBuilder cells = new StringBuilder();
        for (int row = 0; row < 15; row++) {
            for (int col = 0; col < 15; col++) {
                cells.append("<button type=\"button\" class=\"cell\" data-row=\"")
                        .append(row)
                        .append("\" data-col=\"")
                        .append(col)
                        .append("\" aria-label=\"第")
                        .append(row + 1)
                        .append("行第")
                        .append(col + 1)
                        .append("列\"></button>");
            }
        }
        return """
    <section class="card board-card" id="board-page" data-page="board">
      <div class="toolbar board-toolbar">
        <div>
          <div class="kicker">本地双人同屏</div>
          <strong id="turn">黑棋先行</strong>
        </div>
        <div class="toolbar">
          <button type="button" class="btn-ghost" id="undo">悔棋</button>
          <button type="button" class="btn-primary" id="restart">重新开始</button>
        </div>
      </div>
      <p class="hint" id="status">15 × 15 五子棋，轮流落子，先连成五子者获胜。</p>
      <div class="board-wrap">
        <div class="board" id="board" role="grid" aria-label="%s棋盘">%s</div>
      </div>
    </section>
""".formatted(escape(title), cells.toString());
    }

    private static String boardScript() {
        return """
    (function () {
      var size = 15;
      var boardEl = document.getElementById('board');
      var status = document.getElementById('status');
      var turnEl = document.getElementById('turn');
      var cells = boardEl ? boardEl.querySelectorAll('.cell') : [];
      var grid = [];
      var history = [];
      var current = 1;
      var ended = false;
      function reset() {
        grid = [];
        for (var r = 0; r < size; r++) {
          grid[r] = [];
          for (var c = 0; c < size; c++) grid[r][c] = 0;
        }
        history = [];
        current = 1;
        ended = false;
        for (var i = 0; i < cells.length; i++) {
          cells[i].classList.remove('is-black', 'is-white', 'is-win');
        }
        if (turnEl) turnEl.textContent = '黑棋先行';
        if (status) status.textContent = '15 × 15 五子棋，轮流落子，先连成五子者获胜。';
      }
      function stoneClass(value) { return value === 1 ? 'is-black' : 'is-white'; }
      function stoneName(value) { return value === 1 ? '黑棋' : '白棋'; }
      function updateCell(row, col, value) {
        var el = boardEl.querySelector('.cell[data-row=\"' + row + '\"][data-col=\"' + col + '\"]');
        if (!el) return;
        el.classList.remove('is-black', 'is-white', 'is-win');
        if (value) el.classList.add(stoneClass(value));
      }
      function countDir(row, col, dr, dc, value) {
        var n = 0;
        var r = row + dr;
        var c = col + dc;
        while (r >= 0 && r < size && c >= 0 && c < size && grid[r][c] === value) {
          n++;
          r += dr;
          c += dc;
        }
        return n;
      }
      function winnerAt(row, col, value) {
        var dirs = [[1,0],[0,1],[1,1],[1,-1]];
        for (var i = 0; i < dirs.length; i++) {
          var total = 1 + countDir(row, col, dirs[i][0], dirs[i][1], value) + countDir(row, col, -dirs[i][0], -dirs[i][1], value);
          if (total >= 5) return true;
        }
        return false;
      }
      function place(row, col) {
        if (ended || grid[row][col]) return;
        grid[row][col] = current;
        history.push([row, col, current]);
        updateCell(row, col, current);
        if (winnerAt(row, col, current)) {
          ended = true;
          if (status) status.textContent = stoneName(current) + '获胜。可点「重新开始」再来一局。';
          if (turnEl) turnEl.textContent = stoneName(current) + '胜';
          return;
        }
        current = current === 1 ? 2 : 1;
        if (turnEl) turnEl.textContent = '轮到' + stoneName(current);
        if (status) status.textContent = '已落子 ' + history.length + ' 手。';
      }
      if (boardEl) boardEl.addEventListener('click', function (event) {
        var cell = event.target.closest('.cell');
        if (!cell || !boardEl.contains(cell)) return;
        place(parseInt(cell.getAttribute('data-row'), 10), parseInt(cell.getAttribute('data-col'), 10));
      });
      var undo = document.getElementById('undo');
      var restart = document.getElementById('restart');
      if (undo) undo.addEventListener('click', function () {
        if (!history.length || ended && history.length === 0) return;
        var last = history.pop();
        grid[last[0]][last[1]] = 0;
        updateCell(last[0], last[1], 0);
        ended = false;
        current = last[2];
        if (turnEl) turnEl.textContent = history.length ? '轮到' + stoneName(current) : '黑棋先行';
        if (status) status.textContent = history.length ? '已悔棋，当前 ' + history.length + ' 手。' : '15 × 15 五子棋，轮流落子，先连成五子者获胜。';
      });
      if (restart) restart.addEventListener('click', reset);
      reset();
    })();
""";
    }

    private static String wrapShell(
            String title,
            String page,
            String accent,
            String mark,
            String banner,
            String main,
            String script) {
        String brand = isBlank(mark)
                ? "<span style=\"display:block;width:28px;height:28px;border-radius:8px;background:var(--fp-accent);color:#fff;text-align:center;line-height:28px;font-size:11px;font-weight:700\">FP</span>"
                : mark;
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
    main { max-width: 960px; margin: 24px auto; padding: 0 20px 40px; }
    .banner { background: #FFF4E5; color: #8A5A00; border: 1px solid #F5D6A6; border-radius: 10px; padding: 10px 14px; margin-bottom: 16px; font-size: 13px; }
    .banner.muted { background: #EEF6FF; color: #3A5A80; border-color: #C7DEFF; }
    .card { background: var(--fp-surface); border: 1px solid var(--fp-line); border-radius: 14px; padding: 20px; }
    .toolbar { display: flex; flex-wrap: wrap; gap: 10px; align-items: center; }
    .board-toolbar { justify-content: space-between; margin-bottom: 12px; }
    .kicker { font-size: 11px; color: var(--fp-muted); letter-spacing: 0.04em; }
    .fp-input, input, button { font: inherit; }
    .fp-input, input[type="text"], input[type="number"] {
      height: 36px; padding: 0 12px; border: 1px solid var(--fp-line); border-radius: 8px; background: var(--fp-surface-2); color: var(--fp-ink);
    }
    .btn-primary, #run, #restart {
      height: 36px; padding: 0 16px; border: 0; border-radius: 8px;
      background: var(--fp-accent); color: #fff; font-weight: 650; cursor: pointer;
    }
    .btn-primary:hover, #run:hover, #restart:hover { background: var(--fp-hover); }
    .btn-ghost, #undo {
      height: 36px; padding: 0 16px; border: 1px solid var(--fp-line); border-radius: 8px;
      background: var(--fp-surface); color: var(--fp-ink); cursor: pointer;
    }
    a { color: var(--fp-link); }
    .hint { color: var(--fp-muted); font-size: 13px; }
    .result { margin-top: 16px; padding: 16px; border-radius: 10px; background: var(--fp-surface-2); border: 1px solid var(--fp-line); min-height: 64px; }
    .board-wrap { display: flex; justify-content: center; padding: 8px 0 4px; }
    .board {
      display: grid;
      grid-template-columns: repeat(15, 32px);
      grid-template-rows: repeat(15, 32px);
      gap: 0;
      padding: 12px;
      background: #F3E4C8;
      border: 1px solid #E0CDA8;
      border-radius: 12px;
      box-shadow: inset 0 0 0 1px rgba(255,255,255,0.4);
    }
    .cell {
      width: 32px; height: 32px; padding: 0; border: 0; background: transparent;
      position: relative; cursor: pointer;
    }
    .cell::before, .cell::after {
      content: ""; position: absolute; background: #C9A56A;
    }
    .cell::before { left: 0; right: 0; top: 50%%; height: 1px; }
    .cell::after { top: 0; bottom: 0; left: 50%%; width: 1px; }
    .cell.is-black::after, .cell.is-white::after, .cell.is-black::before, .cell.is-white::before { opacity: 0.35; }
    .cell.is-black, .cell.is-white { z-index: 1; }
    .cell.is-black::before, .cell.is-white::before,
    .cell.is-black::after, .cell.is-white::after { /* keep grid faintly behind stones */ }
    .cell.is-black {
      background: radial-gradient(circle at 42%% 38%%, #4A4A4F 0%%, #1D1D1F 58%%, #111 100%%);
      border-radius: 50%%; box-shadow: 0 1px 2px rgba(0,0,0,0.25);
    }
    .cell.is-white {
      background: radial-gradient(circle at 42%% 38%%, #FFFFFF 0%%, #F2F2F7 70%%, #D2D2D7 100%%);
      border-radius: 50%%; box-shadow: 0 1px 2px rgba(0,0,0,0.18);
    }
    .cell.is-win { outline: 2px solid var(--fp-accent); outline-offset: -2px; border-radius: 50%%; }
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
  <main>
    %s
    %s
  </main>
  <script>
%s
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
                brand,
                escape(title),
                banner,
                main,
                script);
    }

    private static String banner(String failureReason) {
        if (!isBlank(failureReason)) {
            return "<div class=\"banner\">这是本地整理的可点击草稿，因为模型未能生成："
                    + escape(failureReason.trim())
                    + "。请审阅或继续用对话修改，不要把它当成模型成品。</div>";
        }
        return "<div class=\"banner muted\">这是本地整理的可点击草稿，请审阅后确认或继续修改。</div>";
    }

    private static String shortLead(Requirement requirement) {
        String spec = requirement == null ? "" : nullToEmpty(requirement.getDescription()).trim();
        if (isBlank(spec)) {
            return "这是可点击的界面草稿，请直接操作，或用右侧对话继续改。";
        }
        String compact = spec.replaceAll("\\s+", " ").trim();
        if (compact.length() > 72) {
            compact = compact.substring(0, 72) + "…";
        }
        return compact;
    }

    private static boolean containsUiPlaceholder(String markup, String lower) {
        String[] needles = {
            "...board...",
            "…board…",
            "... board ...",
            "… board …",
            "...棋盘...",
            "…棋盘…",
            "[棋盘]",
            "此处为棋盘",
            "这里是棋盘",
            "棋盘占位",
            "board goes here",
            "placeholder for the board",
            "<!-- board -->",
            "<!--棋盘-->",
            "lorem ipsum",
            "标题一",
            "示例文字",
            "your content here",
            "[insert board]",
            "{{board}}"
        };
        for (String needle : needles) {
            if (lower.contains(needle.toLowerCase(Locale.ROOT)) || markup.contains(needle)) {
                return true;
            }
        }
        if (markup.contains("棋盘…") || markup.contains("…棋盘") || lower.contains("... board ...")) {
            return true;
        }
        int ellipses = countOf(markup, "……") + countOf(markup, "...");
        return ellipses >= 3 && !hasInteractiveSurface(markup, lower);
    }

    private static boolean looksLikeSpecDocument(String markup, String lower) {
        if (lower.matches("(?s).*<(h[1-3]|p|li)[^>]{0,80}>\\s*(需求背景|背景与目标|验收标准|规则说明|功能范围|待确认问题|需求说明).*")) {
            return true;
        }
        if (markup.contains("需求背景")
                || markup.contains("验收标准")
                || markup.contains("规则说明")
                || markup.contains("对局规则")
                || markup.contains("待确认问题")
                || markup.contains("轮流落子")
                || markup.contains("连成五子")
                || markup.contains("黑棋先行")) {
            String visible = markup.replaceAll("(?is)<[^>]+>", " ").replaceAll("\\s+", " ").trim();
            return visible.length() > 120;
        }
        String visible = markup.replaceAll("(?is)<[^>]+>", " ").replaceAll("\\s+", " ").trim();
        int paragraphs = countOf(lower, "<p");
        return visible.length() > 400 && paragraphs >= 3;
    }

    private static boolean hasInteractiveSurface(String markup, String lower) {
        if (lower.contains("<button")
                || lower.contains("<input")
                || lower.contains("<select")
                || lower.contains("<textarea")
                || lower.contains("<canvas")
                || lower.contains("role=\"grid\"")) {
            return true;
        }
        return hasPlayableBoard(markup, lower, null);
    }

    private static boolean hasPlayableBoard(String markup, String lower, Requirement requirement) {
        int cells = countOf(lower, "class=\"cell\"")
                + countOf(lower, "class='cell'")
                + countOf(lower, "data-row=")
                + countOf(lower, "<td");
        return cells >= minBoardCells(requirement);
    }

    private static int minBoardCells(Requirement requirement) {
        if (requirement != null
                && containsAny(requirementText(requirement), "井字棋", "tic-tac-toe", "tictactoe")) {
            return 9;
        }
        return 81;
    }

    private static boolean scriptBuildsGrid(String html) {
        if (isBlank(html)) {
            return false;
        }
        StringBuilder js = new StringBuilder();
        Matcher scripts = SCRIPT_BLOCK.matcher(html);
        while (scripts.find()) {
            js.append('\n').append(scripts.group(1));
        }
        if (js.isEmpty()) {
            return false;
        }
        String lower = js.toString().toLowerCase(Locale.ROOT);
        boolean creates = lower.contains("createelement")
                || lower.contains("appendchild")
                || lower.contains("innerhtml");
        boolean cells = lower.contains("cell")
                || lower.contains("data-row")
                || lower.contains("dataset.row");
        return creates && cells;
    }

    private static int detectBoardSize(String html, Requirement requirement) {
        if (requirement != null
                && containsAny(requirementText(requirement), "井字棋", "tic-tac-toe", "tictactoe")) {
            return 3;
        }
        return 15;
    }

    private static String boardCells(int size) {
        int n = size < 1 ? 15 : size;
        StringBuilder cells = new StringBuilder();
        cells.append('\n');
        for (int row = 0; row < n; row++) {
            for (int col = 0; col < n; col++) {
                cells.append("<button type=\"button\" class=\"cell\" data-row=\"")
                        .append(row)
                        .append("\" data-col=\"")
                        .append(col)
                        .append("\" aria-label=\"第")
                        .append(row + 1)
                        .append("行 第")
                        .append(col + 1)
                        .append("列\"></button>");
            }
        }
        cells.append('\n');
        return cells.toString();
    }

    private static String stripNonVisual(String html) {
        return html.replaceAll("(?is)<script[^>]*>.*?</script>", " ").replaceAll("(?is)<style[^>]*>.*?</style>", " ");
    }

    private static int countOf(String text, String needle) {
        if (isBlank(text) || isBlank(needle)) {
            return 0;
        }
        int count = 0;
        int from = 0;
        while (true) {
            int at = text.indexOf(needle, from);
            if (at < 0) {
                return count;
            }
            count++;
            from = at + needle.length();
        }
    }

    private static String requirementText(Requirement requirement) {
        if (requirement == null) {
            return "";
        }
        return (nullToEmpty(requirement.getTitle()) + "\n" + nullToEmpty(requirement.getDescription())).toLowerCase(Locale.ROOT);
    }

    private static boolean containsAny(String haystack, String... needles) {
        if (isBlank(haystack) || needles == null) {
            return false;
        }
        String text = haystack.toLowerCase(Locale.ROOT);
        for (String needle : needles) {
            if (needle != null && text.contains(needle.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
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
