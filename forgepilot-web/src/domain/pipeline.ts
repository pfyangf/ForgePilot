import {
  type ArtifactKey,
  type ArtifactVisualState,
  artifactBoardTitle,
  artifactGroups,
  artifactKeysFor,
  artifactLabel,
  artifactShortLabel,
  artifactState,
  currentArtifactKey,
  normalizeScene,
} from './artifacts'

export type PipelineStageId = ArtifactKey
export type NodeVisualState = ArtifactVisualState

export interface PipelineStageDef {
  id: PipelineStageId
  label: string
  group: '需求准备' | '设计与研发' | '验证与交付'
}

export const PIPELINE_STAGE_IDS = artifactKeysFor('FEATURE')

export const PIPELINE_STAGES: PipelineStageDef[] = PIPELINE_STAGE_IDS.map((id) => ({
  id,
  label: artifactLabel(id),
  group: artifactGroups('FEATURE').find((group) => group.artifacts.some((item) => item.key === id))?.name || '设计与研发',
}))

export const PIPELINE_GROUPS = artifactGroups('FEATURE').map((group) => ({
  name: group.name,
  stageIds: group.artifacts.map((item) => item.key),
}))

export const LOOP_STAGE_IDS: PipelineStageId[] = []

export function stageIndex(stage: string, scene?: unknown) {
  return artifactKeysFor(scene).indexOf(stage as ArtifactKey)
}

export function stageDef(stage: string): PipelineStageDef | undefined {
  const id = stage as ArtifactKey
  if (!artifactLabel(id)) return undefined
  const groups = artifactGroups('FEATURE').concat(artifactGroups('BUGFIX'))
  const group = groups.find((item) => item.artifacts.some((artifact) => artifact.key === id))
  return { id, label: artifactLabel(id), group: group?.name || '设计与研发' }
}

export function stageLabel(stage: string) {
  return artifactLabel(stage) || stage
}

export function isLoopStage(_stage: string) {
  return false
}

export function shouldShowDefectLoop(_currentStage: string, _defects?: { status?: string }[]) {
  return false
}

export function defectLoopCaption(_currentStage: string, _defects?: { status?: string }[]) {
  return ''
}

export function nodeVisualState(
  stage: string,
  currentStage: string,
  _currentStageIndex?: number,
  status = '',
  scene?: unknown,
): NodeVisualState {
  return artifactState(stage as ArtifactKey, status, scene, (currentStage as ArtifactKey) || currentArtifactKey(status, scene))
}

export function edgeState(
  fromStage: string,
  currentStage: string,
  currentStageIndex = stageIndex(currentStage),
): 'done' | 'current' | 'todo' {
  const fromIndex = stageIndex(fromStage)
  if (fromIndex < 0) return 'todo'
  if (currentStageIndex > fromIndex) return 'done'
  if (fromStage === currentStage) return 'current'
  return 'todo'
}

export interface MiniNode {
  key: string
  label: string
  state: NodeVisualState
}

export function miniPipeline(status: string, currentStage?: string, scene?: unknown): MiniNode[] {
  const resolved = (currentStage as ArtifactKey) || currentArtifactKey(status, scene)
  return artifactKeysFor(scene).map((key) => ({
    key,
    label: artifactShortLabel(key),
    state: artifactState(key, status, scene, resolved),
  }))
}

/** Only PENDING/RUNNING jobs should pass a generatingKey; failed/timed-out/finished must not. */
export function pipelineNodeState(
  key: string,
  state: NodeVisualState,
  generatingKey?: string | null,
): NodeVisualState | 'generating' {
  if (generatingKey && key === generatingKey) return 'generating'
  return state
}

export function currentStageFromStatus(status: string, scene?: unknown): PipelineStageId {
  return currentArtifactKey(status, scene)
}

export function flowBoardTitle(currentStage: string, status: string) {
  return artifactBoardTitle(status, currentStage)
}

export const IN_PROGRESS_STATUSES = ['待分析', '待需求评审', '设计中', '待设计评审', '待开发', '开发中', '测试中', '待验收', '已完成']

export function isInProgressRequirement(status: string) {
  return IN_PROGRESS_STATUSES.includes(status)
}

export function stageAnchorId(stage: string) {
  return `artifact-${stage}`
}

export { normalizeScene }
