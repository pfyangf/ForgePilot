import { describe, expect, it } from 'vitest'
import { stageActionAudience, visibleNodeActions } from './stageActions'

describe('artifact confirm actions', () => {
  it('only exposes confirm and edit for the current artifact', () => {
    const panel = visibleNodeActions({ currentStage: 'DESIGN', status: '设计中' })
    expect(panel.audience).toBe('current')
    expect(panel.nodes).toHaveLength(1)
    expect(panel.nodes[0].actions.map((item) => item.type)).toEqual(['edit', 'revise', 'confirm'])
    expect(panel.nodes[0].actions.some((item) => item.label.includes('开始编码'))).toBe(true)
  })

  it('hides upcoming actions and keeps look-back modest', () => {
    expect(stageActionAudience('RELEASE', 'REQUIREMENT', '待分析')).toBe('upcoming')
    expect(stageActionAudience('REQUIREMENT', 'DESIGN', '设计中')).toBe('lookback')
    const future = visibleNodeActions({ currentStage: 'DESIGN', status: '设计中', focusedStage: 'RELEASE' })
    expect(future.audience).toBe('upcoming')
    expect(future.nodes).toHaveLength(0)
    const past = visibleNodeActions({ currentStage: 'DESIGN', status: '设计中', focusedStage: 'REQUIREMENT' })
    expect(past.audience).toBe('lookback')
    expect(past.nodes[0].actions).toEqual([{ label: '查看', type: 'focus', stage: 'REQUIREMENT' }])
  })

  it('keeps release confirm as a human gate', () => {
    const release = visibleNodeActions({ currentStage: 'RELEASE', status: '已完成' })
    expect(release.nodes[0].actions.some((item) => item.type === 'confirm' && item.label.includes('发布'))).toBe(true)
  })
})
