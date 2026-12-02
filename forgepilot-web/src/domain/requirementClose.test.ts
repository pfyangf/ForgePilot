import { describe, expect, it } from 'vitest'
import {
  canCloseRequirement,
  canReopenRequirement,
  closeDialogCopy,
  isClosedRequirement,
  reopenDialogCopy,
} from './requirementClose'
import { isInProgressRequirement } from './pipeline'

describe('requirement close policy', () => {
  it('allows close only before release, and treats legacy 已取消 as closed', () => {
    expect(canCloseRequirement('待分析')).toBe(true)
    expect(canCloseRequirement('开发中')).toBe(true)
    expect(canCloseRequirement('已完成')).toBe(true)
    expect(canCloseRequirement('已发布')).toBe(false)
    expect(canCloseRequirement('已关闭')).toBe(false)
    expect(isClosedRequirement('已取消')).toBe(true)
    expect(canReopenRequirement('已关闭')).toBe(true)
    expect(canReopenRequirement('已取消')).toBe(true)
    expect(canReopenRequirement('待分析')).toBe(false)
  })

  it('drops closed items from in-progress and explains that close stops later steps', () => {
    expect(isInProgressRequirement('开发中')).toBe(true)
    expect(isInProgressRequirement('已完成')).toBe(true)
    expect(isInProgressRequirement('已关闭')).toBe(false)
    expect(isInProgressRequirement('已取消')).toBe(false)
    expect(isInProgressRequirement('已发布')).toBe(false)
    expect(closeDialogCopy()).toContain('不会再进入后续流水线环节')
    expect(closeDialogCopy({ runningTaskCount: 1 })).toContain('若无法取消正在运行的任务')
    expect(closeDialogCopy({ runningTaskCount: 1 })).toContain('不会再自动推进或自动合并')
    expect(reopenDialogCopy()).toContain('不会自动开工')
  })
})
