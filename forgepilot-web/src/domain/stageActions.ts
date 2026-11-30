import { type ArtifactKey, artifactLabel, confirmLabel, currentArtifactKey, isEditableArtifact } from './artifacts'

export type NodeActionType = 'confirm' | 'edit' | 'revise' | 'focus'

export interface NodeActionDef {
  label: string
  type: NodeActionType
  stage?: string
}

export interface StageNodeActions {
  stage: string
  actions: NodeActionDef[]
}

export type StageActionAudience = 'current' | 'lookback' | 'upcoming'

export function stageActionAudience(stage: string, currentStage: string, status: string): StageActionAudience {
  if (status === '已发布' && (stage === 'RELEASE' || stage === '发布')) return 'lookback'
  if (stage === currentStage) return 'current'
  const current = currentArtifactKey(status)
  if (stage === current) return 'current'
  const order = ['REQUIREMENT', 'DEFECT', 'DESIGN', 'CODING_PR', 'FIX_PR', 'TEST', 'REGRESSION', 'ACCEPTANCE', 'RELEASE']
  const index = order.indexOf(stage)
  const currentIndex = order.indexOf(currentStage || current)
  if (index >= 0 && currentIndex >= 0 && index < currentIndex) return 'lookback'
  if (index >= 0 && currentIndex >= 0 && index > currentIndex) return 'upcoming'
  return 'upcoming'
}

export function actionsForAudience(node: StageNodeActions, audience: StageActionAudience): NodeActionDef[] {
  if (audience === 'upcoming') return []
  if (audience === 'lookback') return [{ label: '查看', type: 'focus', stage: node.stage }]
  return node.actions
}

export function actionsForArtifact(key: string): NodeActionDef[] {
  const actions: NodeActionDef[] = []
  if (isEditableArtifact(key)) {
    actions.push({ label: '直接编辑', type: 'edit', stage: key })
    actions.push({ label: '按意见更新', type: 'revise', stage: key })
  }
  actions.push({ label: confirmLabel(key), type: 'confirm', stage: key })
  return actions
}

export function visibleNodeActions(options: {
  currentStage: string
  status: string
  focusedStage?: string
}): { title: string; hint: string; audience: StageActionAudience; nodes: StageNodeActions[] } {
  const focused = options.focusedStage || options.currentStage || currentArtifactKey(options.status)
  const audience = stageActionAudience(focused, options.currentStage || currentArtifactKey(options.status), options.status)
  const nodes =
    audience === 'upcoming'
      ? []
      : [{ stage: focused, actions: actionsForAudience({ stage: focused, actions: actionsForArtifact(focused) }, audience) }]

  if (audience === 'lookback') {
    return {
      title: `回看：${artifactLabel(focused)}`,
      hint: '这是已确认的生成物，可回看内容。当前要处理的动作仍在当前环节。',
      audience,
      nodes,
    }
  }
  if (audience === 'upcoming') {
    return {
      title: `尚未到达：${artifactLabel(focused)}`,
      hint: '尚未到达该环节。请先确认当前生成物。',
      audience,
      nodes: [],
    }
  }
  return {
    title: `当前生成物：${artifactLabel(focused)}`,
    hint: '确认即可进入下一环节；要改就直接改，或写一句修改意见。',
    audience,
    nodes,
  }
}
