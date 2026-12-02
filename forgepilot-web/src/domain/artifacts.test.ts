import { describe, expect, it } from 'vitest'
import {
  artifactBoardTitle,
  artifactGroups,
  artifactKeysFor,
  artifactState,
  confirmLabel,
  currentArtifactKey,
  normalizeScene,
} from './artifacts'

describe('artifact confirm model', () => {
  it('uses a shorter bugfix order and the feature order from the mocks', () => {
    expect(artifactKeysFor('FEATURE')).toEqual([
      'REQUIREMENT',
      'PROTOTYPE',
      'VISUAL_DESIGN',
      'DESIGN',
      'CODING_PR',
      'TEST',
      'ACCEPTANCE',
      'RELEASE',
    ])
    expect(artifactKeysFor('BUGFIX')).toEqual(['DEFECT', 'FIX_PR', 'REGRESSION', 'ACCEPTANCE', 'RELEASE'])
    expect(artifactGroups('FEATURE').map((group) => group.name)).toEqual(['需求准备', '设计与研发', '验证与交付'])
  })

  it('maps requirement statuses onto the current artifact', () => {
    expect(currentArtifactKey('待分析')).toBe('REQUIREMENT')
    expect(currentArtifactKey('设计中')).toBe('PROTOTYPE')
    expect(currentArtifactKey('待设计评审')).toBe('DESIGN')
    expect(currentArtifactKey('开发中')).toBe('CODING_PR')
    expect(currentArtifactKey('测试中')).toBe('TEST')
    expect(currentArtifactKey('待验收')).toBe('ACCEPTANCE')
    expect(currentArtifactKey('已完成')).toBe('RELEASE')
    expect(currentArtifactKey('待分析', 'BUGFIX')).toBe('DEFECT')
    expect(currentArtifactKey('开发中', 'BUGFIX')).toBe('FIX_PR')
    expect(normalizeScene('nope')).toBe('FEATURE')
  })

  it('marks earlier artifacts done and later ones todo', () => {
    expect(artifactState('REQUIREMENT', '设计中')).toBe('done')
    expect(artifactState('PROTOTYPE', '设计中')).toBe('current')
    expect(artifactState('DESIGN', '设计中')).toBe('todo')
    expect(artifactState('RELEASE', '设计中')).toBe('todo')
    expect(artifactState('DESIGN', '已发布')).toBe('done')
    expect(confirmLabel('REQUIREMENT')).toContain('进入原型图')
    expect(confirmLabel('PROTOTYPE')).toContain('进入设计稿')
    expect(confirmLabel('DESIGN')).toContain('开始编码')
    expect(artifactBoardTitle('已完成')).toContain('目标分支')
    expect(artifactBoardTitle('已关闭')).toContain('已关闭')
  })
})
