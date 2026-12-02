export interface DocumentReference {
  id?: string | null
  scope: string
  kind?: string | null
  title: string
  body?: string | null
  effectiveNode?: string | null
}

export function referenceScopeLabel(scope: string): string {
  if (scope === 'PLATFORM') return '平台'
  if (scope === 'TENANT') return '公司'
  if (scope === 'PROJECT') return '项目'
  return scope || ''
}

export function referenceKindLabel(kind?: string | null): string {
  if (kind === 'DOCUMENT') return '文档'
  return '规约'
}

export function guidanceItemPath(id: string, projectId?: string | null): string {
  const params = new URLSearchParams()
  params.set('item', id)
  if (projectId) params.set('projectId', projectId)
  return `/guidance?${params.toString()}`
}

export function referenceExcerpt(body?: string | null, max = 80): string {
  if (!body) return ''
  const text = body.replace(/\s+/g, ' ').trim()
  return text.length <= max ? text : `${text.slice(0, max)}…`
}
