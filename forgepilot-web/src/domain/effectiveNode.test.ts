import { describe, expect, it } from 'vitest'
import {
  appliesToEffectiveNode,
  effectiveNodeLabel,
  effectiveNodeOfArtifact,
  groupGuidanceByEffectiveNode,
  normalizeEffectiveNode,
} from './effectiveNode'

describe('effectiveNode', () => {
  it('uses the product labels and maps pipeline artifact keys', () => {
    expect(effectiveNodeLabel('GLOBAL')).toBe('全局')
    expect(effectiveNodeLabel('REQUIREMENT')).toBe('需求')
    expect(effectiveNodeLabel('DESIGN')).toBe('设计')
    expect(effectiveNodeLabel('ENGINEERING')).toBe('研发')
    expect(effectiveNodeLabel('TEST')).toBe('测试')
    expect(effectiveNodeLabel('RELEASE')).toBe('验收与发布')
    expect(normalizeEffectiveNode(' design ')).toBe('DESIGN')
    expect(normalizeEffectiveNode('CODING')).toBe('GLOBAL')
    expect(effectiveNodeOfArtifact('REQUIREMENT')).toBe('REQUIREMENT')
    expect(effectiveNodeOfArtifact('DEFECT')).toBe('REQUIREMENT')
    expect(effectiveNodeOfArtifact('PROTOTYPE')).toBe('DESIGN')
    expect(effectiveNodeOfArtifact('VISUAL_DESIGN')).toBe('DESIGN')
    expect(effectiveNodeOfArtifact('DESIGN')).toBe('DESIGN')
    expect(effectiveNodeOfArtifact('CODING_PR')).toBe('ENGINEERING')
    expect(effectiveNodeOfArtifact('FIX_PR')).toBe('ENGINEERING')
    expect(effectiveNodeOfArtifact('TEST')).toBe('TEST')
    expect(effectiveNodeOfArtifact('REGRESSION')).toBe('TEST')
    expect(effectiveNodeOfArtifact('ACCEPTANCE')).toBe('RELEASE')
    expect(effectiveNodeOfArtifact('RELEASE')).toBe('RELEASE')
  })

  it('applies only 全局 plus the current node', () => {
    expect(appliesToEffectiveNode('GLOBAL', 'REQUIREMENT')).toBe(true)
    expect(appliesToEffectiveNode('REQUIREMENT', 'REQUIREMENT')).toBe(true)
    expect(appliesToEffectiveNode('ENGINEERING', 'REQUIREMENT')).toBe(false)
    expect(appliesToEffectiveNode('TEST', 'REQUIREMENT')).toBe(false)
    expect(appliesToEffectiveNode('RELEASE', 'REQUIREMENT')).toBe(false)
    expect(appliesToEffectiveNode('DESIGN', 'PROTOTYPE')).toBe(true)
    expect(appliesToEffectiveNode('ENGINEERING', 'CODING_PR')).toBe(true)
  })

  it('groups the catalog by 生效节点 and keeps other items in 全局', () => {
    const groups = groupGuidanceByEffectiveNode([
      { id: '1', title: '密钥与令牌保护', effectiveNode: 'GLOBAL' },
      { id: '2', title: '需求说明规约', effectiveNode: 'REQUIREMENT' },
      { id: '3', title: '编码、Draft PR 与代码评审', effectiveNode: 'ENGINEERING' },
      { id: '4', title: '旧条目' },
    ])
    expect(groups.map((group) => group.label)).toEqual(['全局', '需求', '研发'])
    expect(groups[0].items.map((item) => item.title)).toEqual(['密钥与令牌保护', '旧条目'])
    expect(groups[1].items.map((item) => item.title)).toEqual(['需求说明规约'])
  })
})
