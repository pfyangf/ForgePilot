/** GrapesJS is BSD-3-Clause; see forgepilot-web/licenses/grapesjs-BSD-3-Clause.txt. */
export const CANVAS_LIBRARY = 'grapesjs'
export const CANVAS_LICENSE = 'BSD-3-Clause'
export const PROJECT_SCRIPT_ID = 'fp-canvas-project'

export interface PrototypeDocument {
  title: string
  css: string
  body: string
  scripts: string[]
  projectJson: string | null
}

const PROJECT_FENCE = new RegExp(
  `<script[^>]*id=["']${PROJECT_SCRIPT_ID}["'][^>]*>([\\s\\S]*?)</script>`,
  'i',
)

export function parsePrototypeHtml(html: string): PrototypeDocument {
  const raw = html || ''
  const titleMatch = raw.match(/<title[^>]*>([\s\S]*?)<\/title>/i)
  const title = decodeBasic(titleMatch?.[1] ?? '').trim()
  const css = [...raw.matchAll(/<style[^>]*>([\s\S]*?)<\/style>/gi)].map((item) => item[1].trim()).filter(Boolean).join('\n')
  const projectMatch = raw.match(PROJECT_FENCE)
  let projectJson: string | null = null
  if (projectMatch?.[1]?.trim()) {
    const candidate = projectMatch[1].trim()
    if (looksLikeJsonObject(candidate)) projectJson = candidate
  }
  const withoutProject = projectMatch ? raw.replace(PROJECT_FENCE, '') : raw
  const scripts = [...withoutProject.matchAll(/<script\b([^>]*)>([\s\S]*?)<\/script>/gi)]
    .filter((item) => {
      const attrs = item[1] || ''
      if (/\ssrc\s*=/i.test(attrs)) return false
      if (/type\s*=\s*["']application\/json["']/i.test(attrs)) return false
      return Boolean((item[2] || '').trim())
    })
    .map((item) => item[2].trim())
  const bodyMatch = raw.match(/<body[^>]*>([\s\S]*?)<\/body>/i)
  let body = bodyMatch ? bodyMatch[1] : raw
  body = body
    .replace(PROJECT_FENCE, '')
    .replace(/<script\b[^>]*>[\s\S]*?<\/script>/gi, '')
    .trim()
  return { title, css, body, scripts, projectJson }
}

export function composePrototypeHtml(doc: PrototypeDocument): string {
  const title = escapeText(doc.title || '原型')
  const styles = doc.css?.trim() ? `  <style>\n${doc.css.trim()}\n  </style>\n` : ''
  const project = doc.projectJson && looksLikeJsonObject(doc.projectJson)
    ? `  <script type="application/json" id="${PROJECT_SCRIPT_ID}">${doc.projectJson}</script>\n`
    : ''
  const scripts = (doc.scripts || [])
    .map((item) => item.trim())
    .filter(Boolean)
    .map((item) => `  <script>\n${item}\n  </script>`)
    .join('\n')
  return `<!DOCTYPE html>
<html lang="zh-CN">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1" />
  <title>${title}</title>
${styles}</head>
<body>
${doc.body || ''}
${project}${scripts}
</body>
</html>`
}

export function looksLikeJsonObject(value: string): boolean {
  const text = value.trim()
  if (!text.startsWith('{') || !text.endsWith('}')) return false
  try {
    return typeof JSON.parse(text) === 'object' && JSON.parse(text) !== null
  } catch {
    return false
  }
}

function decodeBasic(value: string): string {
  return value
    .replace(/&amp;/g, '&')
    .replace(/&lt;/g, '<')
    .replace(/&gt;/g, '>')
    .replace(/&quot;/g, '"')
}

function escapeText(value: string): string {
  return value.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;')
}


export interface PrototypePageRef {
  id: string
  label: string
}

export interface PrototypeSelection {
  tag: string
  id: string
  className: string
  dataPage: string
  selector: string
  label: string
  outerHTML: string
}

const NOISE_ID = /^(gjs-|c\d+$|i\d+$|tmp-)/i
const WIDGET_ID = /(Label|Btn|Button|Icon|Item|Badge|Chip|Tooltip)$/i
const CHROME_ID = /^(topbar|navbar|header|footer|sidebar|toolbar)$/i

/** Prefer readable screens/sections over GrapesJS component ids. */
export function listPrototypePages(html: string): PrototypePageRef[] {
  const raw = html || ''
  const bodyMatch = raw.match(/<body[^>]*>([\s\S]*?)<\/body>/i)
  const body = bodyMatch ? bodyMatch[1] : raw
  const found: PrototypePageRef[] = []
  const seen = new Set<string>()

  function headingLabel(slice: string, fallback: string): string {
    const heading = slice.match(/<h[1-3][^>]*>([\s\S]*?)<\/h[1-3]>/i)
    if (heading) {
      const text = heading[1].replace(/<[^>]+>/g, '').trim()
      if (text) return text.slice(0, 40)
    }
    const titled = slice.match(/\b(?:aria-label|title|data-label)=["']([^"']+)["']/i)
    if (titled?.[1]?.trim()) return titled[1].trim().slice(0, 40)
    return fallback
  }

  function push(id: string, slice: string, prefer = false) {
    const cleanId = (id || '').trim()
    if (!cleanId || seen.has(cleanId) || NOISE_ID.test(cleanId) || CHROME_ID.test(cleanId)) return
    if (!prefer && WIDGET_ID.test(cleanId)) return
    const label = headingLabel(slice, cleanId)
    // Same readable title usually means nested wrappers of one screen.
    if (found.some((page) => page.label === label)) return
    seen.add(cleanId)
    found.push({ id: cleanId, label })
  }

  let match: RegExpExecArray | null
  const dataPageRe = /<(section|article|main|div|header|nav|aside|footer)([^>]*\bdata-page=["']([^"']+)["'][^>]*)>/gi
  while ((match = dataPageRe.exec(body))) {
    push(match[3], body.slice(match.index, match.index + 500), true)
  }

  const structuralRe = /<(section|article|main)([^>]*\bid=["']([^"']+)["'][^>]*)>/gi
  while ((match = structuralRe.exec(body))) {
    push(match[3], body.slice(match.index, match.index + 500), true)
  }

  if (found.length === 0) {
    const divRe = /<div([^>]*\bid=["']([^"']+)["'][^>]*)>/gi
    while ((match = divRe.exec(body))) {
      push(match[2], body.slice(match.index, match.index + 400), false)
      if (found.length >= 8) break
    }
  }

  if (found.length === 0) {
    return [{ id: 'main', label: '当前屏' }]
  }
  return found
}

export function describePrototypeSelection(selection: PrototypeSelection | null | undefined): string {
  if (!selection) return ''
  const bits = [selection.tag]
  if (selection.id) bits.push(`#${selection.id}`)
  else if (selection.dataPage) bits.push(`[data-page=${selection.dataPage}]`)
  else if (selection.className) bits.push(`.${selection.className.trim().split(/\s+/)[0]}`)
  const summary = selection.label?.trim()
  if (summary) return `${bits.join('')}「${summary.slice(0, 24)}」`
  return bits.join('') || selection.selector
}

export function buildLocalEditInstruction(userText: string, selection: PrototypeSelection): string {
  const desc = describePrototypeSelection(selection)
  const html = (selection.outerHTML || '').slice(0, 2500)
  return [
    userText.trim(),
    '',
    '【局部修改】用户在预览里点选了下面这个元素。请优先只改这一块及其必要的附属样式/脚本，其它区域保持不变；仍须输出完整单文件 HTML。',
    `将修改：${desc}`,
    `CSS 选择器：${selection.selector}`,
    `标签：${selection.tag}`,
    selection.id ? `id：${selection.id}` : '',
    selection.dataPage ? `data-page：${selection.dataPage}` : '',
    '选中节点 outerHTML：',
    html,
  ]
    .filter((line) => line !== '')
    .join('\n')
}

const PICK_SCRIPT = `(() => {
  if (window.__fpPickBound) return;
  window.__fpPickBound = true;
  let pick = false;
  let selected = null;
  function cssPath(el) {
    if (!el || el === document.body || el === document.documentElement) return 'body';
    if (el.id) return '#' + (window.CSS && CSS.escape ? CSS.escape(el.id) : el.id.replace(/"/g, '\\\\"'));
    const parts = [];
    let node = el;
    while (node && node.nodeType === 1 && node !== document.body) {
      let part = node.tagName.toLowerCase();
      if (node.id) {
        parts.unshift('#' + (window.CSS && CSS.escape ? CSS.escape(node.id) : node.id));
        break;
      }
      const parent = node.parentElement;
      if (parent) {
        const siblings = Array.prototype.filter.call(parent.children, function (child) {
          return child.tagName === node.tagName;
        });
        if (siblings.length > 1) {
          part += ':nth-of-type(' + (Array.prototype.indexOf.call(siblings, node) + 1) + ')';
        }
      }
      parts.unshift(part);
      node = parent;
    }
    return parts.join(' > ') || 'body';
  }
  function clear() {
    if (selected) {
      selected.style.outline = selected.getAttribute('data-fp-outline') || '';
      selected.removeAttribute('data-fp-outline');
      selected = null;
    }
  }
  function report(el) {
    clear();
    if (!el || el === document.documentElement || el === document.body) {
      parent.postMessage({ source: 'fp-proto', type: 'clear' }, '*');
      return;
    }
    selected = el;
    el.setAttribute('data-fp-outline', el.style.outline || '');
    el.style.outline = '2px solid #007AFF';
    el.style.outlineOffset = '2px';
    const text = (el.innerText || el.getAttribute('aria-label') || '').trim().replace(/\\s+/g, ' ').slice(0, 80);
    parent.postMessage({
      source: 'fp-proto',
      type: 'select',
      payload: {
        tag: el.tagName.toLowerCase(),
        id: el.id || '',
        className: typeof el.className === 'string' ? el.className : '',
        dataPage: el.getAttribute('data-page') || '',
        selector: cssPath(el),
        label: text || el.tagName.toLowerCase(),
        outerHTML: (el.outerHTML || '').slice(0, 2500),
      },
    }, '*');
  }
  window.addEventListener('message', function (ev) {
    const data = ev.data || {};
    if (data.source !== 'fp-proto-host') return;
    if (data.type === 'set-pick') {
      pick = !!data.value;
      document.documentElement.style.cursor = pick ? 'crosshair' : '';
      if (!pick) clear();
    }
    if (data.type === 'clear') clear();
    if (data.type === 'scroll-page' && data.id) {
      const target = document.getElementById(data.id) || document.querySelector('[data-page="' + data.id.replace(/"/g, '') + '"]');
      if (target) target.scrollIntoView({ block: 'start', behavior: 'smooth' });
    }
  });
  document.addEventListener('click', function (ev) {
    if (!pick) return;
    ev.preventDefault();
    ev.stopPropagation();
    report(ev.target);
  }, true);
  parent.postMessage({ source: 'fp-proto', type: 'ready' }, '*');
})();`

/** Inject pick-mode helper into a sandbox preview document. */
export function withPreviewPickScript(html: string): string {
  const script = `<script data-fp-pick="1">\n${PICK_SCRIPT}\n</script>`
  if (!html || !html.trim()) {
    return `<!DOCTYPE html><html><body>${script}</body></html>`
  }
  if (/data-fp-pick=["']1["']/i.test(html)) return html
  if (/<\/body>/i.test(html)) {
    return html.replace(/<\/body>/i, `${script}</body>`)
  }
  return `${html}\n${script}`
}
