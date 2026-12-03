import { describe, expect, it } from 'vitest'
import {
  currentStageFromStatus,
  edgeState,
  flowBoardTitle,
  miniPipeline,
  pipelineNodeState,
  nodeVisualState,
  stageIndex,
} from './pipeline'

describe('artifact pipeline visual states', () => {
  it('marks completed and current artifacts on the main track', () => {
    expect(nodeVisualState('REQUIREMENT', 'ACCEPTANCE', undefined, '待验收')).toBe('done')
    expect(nodeVisualState('ACCEPTANCE', 'ACCEPTANCE', undefined, '待验收')).toBe('current')
    expect(nodeVisualState('RELEASE', 'ACCEPTANCE', undefined, '待验收')).toBe('todo')
    expect(edgeState('ACCEPTANCE', 'ACCEPTANCE')).toBe('current')
    expect(edgeState('TEST', 'ACCEPTANCE')).toBe('done')
  })

  it('builds a compact workbench pipeline from status and scene', () => {
    const acceptance = miniPipeline('待验收')
    expect(acceptance.map((item) => item.state)).toEqual(['done', 'done', 'done', 'done', 'done', 'done', 'current', 'todo'])
    expect(acceptance.map((item) => item.label)).toEqual([
      '需求说明',
      '原型图',
      '设计稿',
      '设计文档',
      '编码和 PR',
      '测试结果',
      '验收',
      '发布',
    ])
    const released = miniPipeline('已发布')
    expect(released.every((item) => item.state === 'done')).toBe(true)
    const coding = miniPipeline('开发中')
    expect(coding.find((item) => item.key === 'CODING_PR')?.state).toBe('current')
    const bugfix = miniPipeline('测试中', undefined, 'BUGFIX')
    expect(bugfix.map((item) => item.key)).toEqual(['DEFECT', 'FIX_PR', 'REGRESSION', 'ACCEPTANCE', 'RELEASE'])
    expect(bugfix.find((item) => item.key === 'REGRESSION')?.state).toBe('current')
  })

  it('maps statuses and writes a concrete board title', () => {
    expect(currentStageFromStatus('待验收')).toBe('ACCEPTANCE')
    expect(stageIndex('RELEASE')).toBe(7)
    expect(flowBoardTitle('RELEASE', '已完成')).toContain('目标分支')
  })

  it('marks only the generating artifact as generating, not failed or idle nodes', () => {
    expect(pipelineNodeState('PROTOTYPE', 'current', 'PROTOTYPE')).toBe('generating')
    expect(pipelineNodeState('PROTOTYPE', 'current', '')).toBe('current')
    expect(pipelineNodeState('PROTOTYPE', 'current', 'VISUAL_DESIGN')).toBe('current')
    expect(pipelineNodeState('VISUAL_DESIGN', 'todo', 'VISUAL_DESIGN')).toBe('generating')
    expect(pipelineNodeState('REQUIREMENT', 'done', 'PROTOTYPE')).toBe('done')
  })
})
