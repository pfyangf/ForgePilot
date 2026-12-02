import { describe, expect, it } from 'vitest'
import { CANVAS_LICENSE, composePrototypeHtml, parsePrototypeHtml } from './prototypeCanvas'

describe('prototypeCanvas', () => {
  it('keeps GrapesJS on a production-free license', () => {
    expect(CANVAS_LICENSE).toBe('BSD-3-Clause')
  })

  it('round-trips body, css, scripts and project json without executing anything', () => {
    const html = `<!DOCTYPE html>
<html lang="zh-CN">
<head>
  <title>五子棋对战</title>
  <style>body{background:#F5F5F7}</style>
</head>
<body>
  <div id="board" data-page="board" class="board"></div>
  <script type="application/json" id="fp-canvas-project">{"pages":[{"id":"main"}]}</script>
  <script>
    document.getElementById('board')?.addEventListener('click', function () {})
  </script>
</body>
</html>`
    const parsed = parsePrototypeHtml(html)
    expect(parsed.title).toBe('五子棋对战')
    expect(parsed.css).toContain('#F5F5F7')
    expect(parsed.body).toContain('id="board"')
    expect(parsed.body).not.toContain('<script')
    expect(parsed.projectJson).toContain('"pages"')
    expect(parsed.scripts.join('\n')).toContain("getElementById('board')")
    const next = composePrototypeHtml(parsed)
    const again = parsePrototypeHtml(next)
    expect(again.body).toContain('data-page="board"')
    expect(again.scripts).toHaveLength(1)
    expect(again.projectJson).toContain('main')
    expect(next).not.toContain('origin/dev')
  })

  it('drops external script src when composing a stored document', () => {
    const parsed = parsePrototypeHtml(
      `<html><body><h1>页面</h1><script src="https://evil.example/x.js"></script><script>var ok=1</script></body></html>`,
    )
    expect(parsed.scripts).toEqual(['var ok=1'])
    expect(composePrototypeHtml(parsed)).not.toContain('evil.example')
  })
})
