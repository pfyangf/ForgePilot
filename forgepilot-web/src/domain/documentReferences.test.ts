import { describe, expect, it } from 'vitest'
import {
  guidanceItemPath,
  referenceExcerpt,
  referenceKindLabel,
  referenceScopeLabel,
} from './documentReferences'

describe('document references', () => {
  it('labels platform tenant and project scopes for the guidance catalog', () => {
    expect(referenceScopeLabel('PLATFORM')).toBe('平台')
    expect(referenceScopeLabel('TENANT')).toBe('公司')
    expect(referenceScopeLabel('PROJECT')).toBe('项目')
    expect(referenceKindLabel('CONVENTION')).toBe('规约')
    expect(referenceKindLabel('DOCUMENT')).toBe('文档')
  })

  it('builds a deep link into 规约与文档 and clips the excerpt', () => {
    expect(guidanceItemPath('g1', 'p1')).toBe('/guidance?item=g1&projectId=p1')
    expect(referenceExcerpt('平台要求提交说明写明时机')).toBe('平台要求提交说明写明时机')
    expect(referenceExcerpt('x'.repeat(90)).endsWith('…')).toBe(true)
  })
})
