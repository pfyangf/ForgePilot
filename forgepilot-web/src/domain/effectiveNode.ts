export const EFFECTIVE_NODES = ['GLOBAL', 'REQUIREMENT', 'DESIGN', 'ENGINEERING', 'TEST', 'RELEASE'] as const
export type EffectiveNode = (typeof EFFECTIVE_NODES)[number]

export const EFFECTIVE_NODE_LABELS: Record<EffectiveNode, string> = {
  GLOBAL: '全局',
  REQUIREMENT: '需求',
  DESIGN: '设计',
  ENGINEERING: '研发',
  TEST: '测试',
  RELEASE: '验收与发布',
}

export function normalizeEffectiveNode(node?: string | null): EffectiveNode {
  const value = (node || '').trim().toUpperCase()
  return (EFFECTIVE_NODES as readonly string[]).includes(value) ? (value as EffectiveNode) : 'GLOBAL'
}

export function effectiveNodeLabel(node?: string | null) {
  return EFFECTIVE_NODE_LABELS[normalizeEffectiveNode(node)]
}

export function effectiveNodeOfArtifact(artifactKey?: string | null): EffectiveNode | null {
  switch (artifactKey) {
    case 'REQUIREMENT':
    case 'DEFECT':
      return 'REQUIREMENT'
    case 'PROTOTYPE':
    case 'VISUAL_DESIGN':
    case 'DESIGN':
      return 'DESIGN'
    case 'CODING_PR':
    case 'FIX_PR':
      return 'ENGINEERING'
    case 'TEST':
    case 'REGRESSION':
      return 'TEST'
    case 'ACCEPTANCE':
    case 'RELEASE':
      return 'RELEASE'
    default:
      return null
  }
}

export function appliesToEffectiveNode(effectiveNode?: string | null, artifactKey?: string | null) {
  const node = normalizeEffectiveNode(effectiveNode)
  if (node === 'GLOBAL') return true
  if (!artifactKey) return true
  return node === effectiveNodeOfArtifact(artifactKey)
}

export function groupGuidanceByEffectiveNode<T extends { effectiveNode?: string | null }>(items: T[]) {
  return EFFECTIVE_NODES.map((node) => ({
    node,
    label: EFFECTIVE_NODE_LABELS[node],
    items: items.filter((item) => normalizeEffectiveNode(item.effectiveNode) === node),
  })).filter((group) => group.items.length > 0)
}
