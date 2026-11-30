export const SCENE_KEYS = ['FEATURE', 'BUGFIX'] as const
export type SceneKey = (typeof SCENE_KEYS)[number]

export const ARTIFACT_KEYS = [
  'REQUIREMENT',
  'DESIGN',
  'CODING_PR',
  'TEST',
  'ACCEPTANCE',
  'RELEASE',
  'DEFECT',
  'FIX_PR',
  'REGRESSION',
] as const
export type ArtifactKey = (typeof ARTIFACT_KEYS)[number]
export type ArtifactGroupName = '需求准备' | '设计与研发' | '验证与交付'
export type ArtifactVisualState = 'done' | 'current' | 'todo'

export const FEATURE_ARTIFACT_KEYS: ArtifactKey[] = [
  'REQUIREMENT',
  'DESIGN',
  'CODING_PR',
  'TEST',
  'ACCEPTANCE',
  'RELEASE',
]
export const BUGFIX_ARTIFACT_KEYS: ArtifactKey[] = ['DEFECT', 'FIX_PR', 'REGRESSION', 'ACCEPTANCE', 'RELEASE']

export const ARTIFACT_META: Record<ArtifactKey, { label: string; group: ArtifactGroupName; shortLabel: string }> = {
  REQUIREMENT: { label: '需求说明', group: '需求准备', shortLabel: '需求说明' },
  DESIGN: { label: '设计文档', group: '设计与研发', shortLabel: '设计文档' },
  CODING_PR: { label: '编码和 Draft PR', group: '设计与研发', shortLabel: '编码和 PR' },
  TEST: { label: '测试结果', group: '验证与交付', shortLabel: '测试结果' },
  ACCEPTANCE: { label: '验收', group: '验证与交付', shortLabel: '验收' },
  RELEASE: { label: '发布', group: '验证与交付', shortLabel: '发布' },
  DEFECT: { label: '缺陷说明', group: '需求准备', shortLabel: '缺陷说明' },
  FIX_PR: { label: '修复与 Draft PR', group: '设计与研发', shortLabel: '修复和 PR' },
  REGRESSION: { label: '回归测试', group: '验证与交付', shortLabel: '回归测试' },
}

export const ARTIFACT_GROUPS: ArtifactGroupName[] = ['需求准备', '设计与研发', '验证与交付']

export const DEFAULT_BRANCH_RULE = 'fp/{requirementCode}'

export function normalizeScene(value: unknown): SceneKey {
  return value === 'BUGFIX' ? 'BUGFIX' : 'FEATURE'
}

export function artifactKeysFor(scene: unknown): ArtifactKey[] {
  return normalizeScene(scene) === 'BUGFIX' ? BUGFIX_ARTIFACT_KEYS : FEATURE_ARTIFACT_KEYS
}

export function artifactLabel(key: string) {
  return ARTIFACT_META[key as ArtifactKey]?.label || key
}

export function artifactShortLabel(key: string) {
  return ARTIFACT_META[key as ArtifactKey]?.shortLabel || artifactLabel(key)
}

export function confirmLabel(key: string) {
  switch (key) {
    case 'REQUIREMENT':
      return '确认需求说明，生成设计文档'
    case 'DESIGN':
      return '确认设计文档，开始编码'
    case 'CODING_PR':
      return '确认 Draft PR'
    case 'TEST':
      return '确认测试结果，进入验收'
    case 'ACCEPTANCE':
      return '确认验收，进入发布'
    case 'RELEASE':
      return '确认发布'
    case 'DEFECT':
      return '确认缺陷说明，开始修复'
    case 'FIX_PR':
      return '确认修复与 Draft PR'
    case 'REGRESSION':
      return '确认回归测试，进入验收'
    default:
      return '确认，进入下一环节'
  }
}

export function currentArtifactKey(status: string, scene?: unknown, waitingApproval = false): ArtifactKey {
  const bugfix = normalizeScene(scene) === 'BUGFIX'
  switch (status) {
    case '待分析':
    case '待需求评审':
      return bugfix ? 'DEFECT' : 'REQUIREMENT'
    case '设计中':
    case '待设计评审':
      return bugfix ? 'DEFECT' : 'DESIGN'
    case '待开发':
    case '开发中':
      return bugfix ? 'FIX_PR' : 'CODING_PR'
    case '测试中':
      return bugfix ? 'REGRESSION' : 'TEST'
    case '待验收':
      return 'ACCEPTANCE'
    case '已完成':
    case '已发布':
      return 'RELEASE'
    default:
      return bugfix ? 'DEFECT' : 'REQUIREMENT'
  }
}

export function artifactState(
  key: ArtifactKey,
  status: string,
  scene?: unknown,
  current = currentArtifactKey(status, scene),
): ArtifactVisualState {
  if (status === '已发布') return 'done'
  const keys = artifactKeysFor(scene)
  const index = keys.indexOf(key)
  const currentIndex = keys.indexOf(current)
  if (index < 0) return 'todo'
  if (index < currentIndex) return 'done'
  if (index === currentIndex) return 'current'
  return 'todo'
}

export function artifactGroups(scene?: unknown, current?: ArtifactKey, status = '') {
  const keys = artifactKeysFor(scene)
  const resolved = current || currentArtifactKey(status, scene)
  return ARTIFACT_GROUPS.map((name) => ({
    name,
    artifacts: keys
      .filter((key) => ARTIFACT_META[key].group === name)
      .map((key) => ({
        key,
        label: ARTIFACT_META[key].label,
        state: artifactState(key, status, scene, resolved),
      })),
  })).filter((group) => group.artifacts.length > 0)
}

export function artifactBoardTitle(status: string, current?: string) {
  if (status === '已发布') return '需求已发布，这条流水线已经走完'
  if (status === '已取消') return '这条需求已取消'
  if (status === '已完成') return '验收已通过，发布前请确认要合并的目标分支'
  const label = artifactLabel(current || currentArtifactKey(status))
  if (current === 'DESIGN' || status === '设计中' || status === '待设计评审') {
    return `当前生成物：${label}。确认后将按已绑定的工具和仓库自动开始编码。`
  }
  if (current === 'CODING_PR' || current === 'FIX_PR') {
    return `当前生成物：${label}。确认不会自动合并。`
  }
  return `当前生成物：${label}。确认即可进入下一环节，要改就直接改或写一句修改意见。`
}

export function isEditableArtifact(key: string) {
  return key === 'REQUIREMENT' || key === 'DESIGN' || key === 'DEFECT'
}

export function sceneName(scene: unknown) {
  return normalizeScene(scene) === 'BUGFIX' ? '缺陷修复' : '新功能'
}
