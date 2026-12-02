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
