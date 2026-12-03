package com.forgepilot.project.asset;

import static org.assertj.core.api.Assertions.assertThat;

import com.forgepilot.project.domain.AssetLibraryItem;
import com.forgepilot.project.domain.Requirement;
import java.util.List;
import org.junit.jupiter.api.Test;

class PrototypeHtmlTest {

    @Test
    void extractHtmlFromFenceAndRejectPlainText() {
        String fenced = "说明如下：\n```html\n<!DOCTYPE html><html><body>你好</body></html>\n```\n";
        assertThat(PrototypeHtml.extractHtml(fenced)).contains("<!DOCTYPE html>");
        assertThat(PrototypeHtml.extractHtml("只是一段说明，没有标记")).isNull();
    }

    @Test
    void fallbackIsClickableStructuredDraftWithHonestLabel() {
        Requirement requirement = new Requirement();
        requirement.setTitle("九九乘法表");
        requirement.setDescription("增加一个输入框输入一个数字 输入完展示到这个数字的乘法表");
        AssetLibraryItem blue = color("品牌蓝", "#007AFF");
        String html = PrototypeHtml.fallback(requirement, List.of(blue), "模型接口返回 HTTP 401：Invalid API key");
        assertThat(html)
                .contains("本地整理的可点击草稿")
                .contains("HTTP 401")
                .contains("#F5F5F7")
                .contains("#007AFF")
                .contains("增加一个输入框输入一个数字")
                .contains("id=\"run\"")
                .doesNotContain("origin/dev");
        assertThat(html.toLowerCase()).doesNotContain("github.com/");
        assertThat(PrototypeHtml.listPages(html)).isNotEmpty();
    }

    @Test
    void applyingColorAndComponentUpdatesHtml() {
        Requirement requirement = new Requirement();
        requirement.setTitle("演示");
        String html = PrototypeHtml.fallback(requirement, List.of(), null);
        var color = PrototypeHtml.applyAsset(html, color("品牌蓝", "#0A84FF"));
        assertThat(color.applied()).isTrue();
        assertThat(color.html()).contains("#0A84FF");
        AssetLibraryItem button = new AssetLibraryItem();
        button.setKind("COMPONENT");
        button.setName("主键按钮");
        button.setContent("<button type=\"button\" class=\"btn-primary\">写入</button>");
        var inserted = PrototypeHtml.applyAsset(color.html(), button);
        assertThat(inserted.applied()).isTrue();
        assertThat(inserted.html()).contains("写入");
    }

    @Test
    void boardGameFallbackRendersPlayableGridInsteadOfSpecText() {
        Requirement requirement = new Requirement();
        requirement.setTitle("五子棋对战");
        requirement.setDescription("15×15 本地双人同屏，黑棋先行，先连成五子获胜。请写清规则。");
        String html = PrototypeHtml.fallback(requirement, List.of(), "模型返回了说明文档");
        assertThat(html)
                .contains("本地整理的可点击草稿")
                .contains("模型返回了说明文档")
                .contains("data-page=\"board\"")
                .contains("id=\"board\"")
                .contains("data-row=\"14\"")
                .contains("data-col=\"14\"")
                .contains("id=\"restart\"")
                .doesNotContain("...board...")
                .doesNotContain("请写清规则");
        assertThat(html.split("class=\"cell\"", -1).length - 1).isEqualTo(225);
        assertThat(PrototypeHtml.isBoardGame(requirement)).isTrue();
    }

    @Test
    void shouldRejectDocumentLikePlaceholderPrototype() {
        String dump = """
                <!DOCTYPE html><html><body>
                <h1>五子棋对战</h1>
                <p>15 × 15本地双人同屏黑棋先行</p>
                <p>规则说明：双方轮流落子，先连成五子者获胜。</p>
                <p>...board...</p>
                <p>……</p>
                </body></html>
                """;
        Requirement gomoku = new Requirement();
        gomoku.setTitle("五子棋对战");
        gomoku.setDescription("15×15 本地双人同屏，黑棋先行。");
        assertThat(PrototypeHtml.shouldRejectAsNonUi(dump, gomoku)).isTrue();
        assertThat(PrototypeHtml.isUsable(dump, gomoku)).isFalse();
        assertThat(PrototypeHtml.shouldRejectAsNonUi("<!DOCTYPE html><html><body><h1>人事原型</h1></body></html>"))
                .isTrue();
        assertThat(PrototypeHtml.shouldRejectAsNonUi(
                        "<!DOCTYPE html><html><body><h1>五子棋对战</h1><p>对局规则</p><div class=\"board\" id=\"board\"></div></body></html>",
                        gomoku))
                .isTrue();
        String playable = PrototypeHtml.fallback(gomoku, List.of(), null);
        assertThat(PrototypeHtml.isUsable(playable, gomoku)).isTrue();
        assertThat(PrototypeHtml.extractHtml(dump)).contains("...board...");
        assertThat(PrototypeHtml.shouldRejectAsNonUi(
                        "<!DOCTYPE html><html><body><h1>标题一</h1><p>Lorem ipsum dolor sit amet</p><p>示例文字</p></body></html>"))
                .isTrue();
    }

    @Test
    void materializePlayableBoardWritesCellsFromScriptBuiltGrid() {
        Requirement gomoku = new Requirement();
        gomoku.setTitle("五子棋对战");
        gomoku.setDescription("15×15 本地双人同屏，黑棋先行。");
        String raw = """
                <!DOCTYPE html><html><body>
                <h1>五子棋 · 本地双人对战</h1>
                <button type="button" id="undoBtn">悔棋</button>
                <button type="button" id="restartBtn">重新开始</button>
                <div id="board" class="board" role="grid" aria-label="15乘15五子棋棋盘"></div>
                <script>
                  const SIZE = 15;
                  const boardEl = document.getElementById('board');
                  boardEl.innerHTML = '';
                  for (let r = 0; r < SIZE; r++) {
                    for (let c = 0; c < SIZE; c++) {
                      const cell = document.createElement('button');
                      cell.className = 'cell';
                      cell.dataset.row = String(r);
                      cell.dataset.col = String(c);
                      boardEl.appendChild(cell);
                    }
                  }
                </script>
                </body></html>
                """;
        assertThat(PrototypeHtml.shouldRejectAsNonUi(raw, gomoku)).isTrue();
        String materialized = PrototypeHtml.materializePlayableBoard(raw, gomoku);
        assertThat(materialized.split("class=\"cell\"", -1).length - 1).isEqualTo(225);
        assertThat(PrototypeHtml.isUsable(materialized, gomoku)).isTrue();
        assertThat(PrototypeHtml.materializePlayableBoard(raw, gomoku)).isEqualTo(materialized);
        assertThat(PrototypeHtml.materializePlayableBoard(
                        "<!DOCTYPE html><html><body><div id=\"board\" class=\"board\"></div></body></html>",
                        gomoku))
                .doesNotContain("data-row");
    }

    private static AssetLibraryItem color(String name, String value) {
        AssetLibraryItem item = new AssetLibraryItem();
        item.setKind("COLOR");
        item.setName(name);
        item.setContent(value);
        return item;
    }
}
