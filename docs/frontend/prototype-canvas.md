# 原型图画布

进入「原型图」后，工作台中间嵌入开源网页画布 [GrapesJS](https://github.com/GrapesJS/grapesjs)（核心包 `grapesjs` 0.23.x）。模型仍通过项目已绑定的模型生成单文件 HTML，前端把文档加载到画布中可视化编辑，并保留右侧对话微调和左侧页面 / 素材库。

## 许可证

已核对 GrapesJS 官方 `LICENSE`（仓库 `packages/core/LICENSE` 与 npm 包内 LICENSE）：**BSD-3-Clause**，可在本产品中使用，无需购买商业许可证密钥。完整条文见 `forgepilot-web/licenses/grapesjs-BSD-3-Clause.txt`。

未选用的方案：

- **tldraw**：官方条款明确，生产环境需要 trial / hobby / commercial 许可证密钥，未购买不得用于生产，因此排除。
- **Craft.js、Puck**：均为 MIT，但以 React 为中心；本工作台是 Vue 3，接入成本高于 GrapesJS。
- **Excalidraw**：MIT，更适合白板草图，不能直接生成可点击的界面原型（例如可见的五子棋棋盘）。
- **GrapesJS Studio SDK**：是面向嵌入的商业套件，与开源核心不同，未使用。
- **Penpot / 完整设计套件**：体积和守护进程不适合 2GB 测试机，此前已排除。

## 安全边界

可点击预览仍使用原来的 `iframe`：`sandbox="allow-scripts"`、`srcdoc`，**不加** `allow-same-origin`。GrapesJS 编辑器运行在工作台页面里，以便操作画布 DOM；解析 HTML 时关闭脚本和内联事件（`allowScripts` / `allowUnsafeAttr` 均为 false）。原型里的脚本只保存在文档中，在「可点击预览」沙箱里运行。编辑器关闭遥测，也不从 CDN 拉取图标字体。

## 持久化

画布导出为完整 HTML 文档，作为原型图的一版产物保存。可选地在文档中写入 `id="fp-canvas-project"` 的 JSON，便于再次打开时恢复编辑器状态。不新增 Redis、消息队列、对象存储或独立 Docker 服务。

## 根据需求说明重新生成

原型图节点提供一键「根据需求说明重新生成」。它按当前已确认的需求说明，加上全局和设计节点规约，后台异步生成完整新版，不要求先写修改意见。成功后追加「第 N 版」并切换过去，旧版保留在版本切换里。失败（含模型 429）保留当前画布和历史版本，展示可读原因，可再点同一按钮重试。不会进入设计稿或编码，也不会自动合并。若需求仍停在需求说明且首次生成失败，继续使用「重试生成原型图」，不会把已进入后续环节的需求拉回来。
