import { describe, expect, it } from 'vitest'
import { CANVAS_LICENSE, buildLocalEditInstruction, composePrototypeHtml, listPrototypePages, parsePrototypeHtml, withPreviewPickScript } from './prototypeCanvas'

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

describe('listPrototypePages', () => {
  it('prefers data-page screens over widget ids', () => {
    const html = `<!DOCTYPE html><html><body>
      <div id="app">
        <section data-page="home"><h1>首页</h1><span id="turnLabel">回合</span></section>
        <section data-page="settings"><h2>设置</h2></section>
      </div>
    </body></html>`
    expect(listPrototypePages(html)).toEqual([
      { id: 'home', label: '首页' },
      { id: 'settings', label: '设置' },
    ])
  })


  it('dedupes nested wrappers that share the same heading label', () => {
    const html = `<html><body>
      <section data-page="board-wrap"><h2>对局棋盘</h2><div id="board" data-page="board"><h2>对局棋盘</h2></div></section>
      <section data-page="info"><h2>对局信息</h2></section>
    </body></html>`
    expect(listPrototypePages(html)).toEqual([
      { id: 'board-wrap', label: '对局棋盘' },
      { id: 'info', label: '对局信息' },
    ])
  })

  it('falls back to 当前屏 when nothing useful is marked', () => {
    expect(listPrototypePages('<html><body><p>hello</p></body></html>')).toEqual([
      { id: 'main', label: '当前屏' },
    ])
  })
})

describe('local edit helpers', () => {
  it('builds a local-edit instruction with the selected outerHTML', () => {
    const instruction = buildLocalEditInstruction('改成绿色', {
      tag: 'button',
      id: 'undo',
      className: 'btn',
      dataPage: '',
      selector: '#undo',
      label: '悔棋',
      outerHTML: '<button id="undo">悔棋</button>',
    })
    expect(instruction).toContain('【局部修改】')
    expect(instruction).toContain('将修改：button#undo「悔棋」')
    expect(instruction).toContain('<button id="undo">悔棋</button>')
    expect(instruction.startsWith('改成绿色')).toBe(true)
  })

  it('injects the pick script once into preview html', () => {
    const once = withPreviewPickScript('<!DOCTYPE html><html><body><div id="board"></div></body></html>')
    expect(once).toContain('data-fp-pick="1"')
    expect(once).toContain('fp-proto-host')
    const twice = withPreviewPickScript(once)
    expect(twice.match(/data-fp-pick="1"/g)?.length).toBe(1)
  })
})
