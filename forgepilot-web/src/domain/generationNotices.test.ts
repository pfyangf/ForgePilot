import { describe, expect, it } from 'vitest'
import { isFailureNotice, isRegenerateJob, sanitizeDisplayedNotice } from './generationNotices'

describe('generationNotices', () => {
  it('treats kept-draft messages as failures, including sanitized 429 copy', () => {
    expect(
      isFailureNotice(
        '未能按意见重新生成：当前免费模型额度已满，请稍后重试。已保留原稿。可检查项目绑定的模型，或改用直接编辑。',
      ),
    ).toBe(true)
    expect(isFailureNotice('根据需求说明重新生成原型图失败：模型接口当前请求过于频繁，请稍后重试。已保留当前画布和已有版本。')).toBe(true)
    expect(isFailureNotice('生成物已按意见更新，确认后进入下一环节')).toBe(false)
    expect(isFailureNotice('已根据需求说明重新生成第2版原型。上一版仍可在版本切换中查看。')).toBe(false)
  })

  it('recognizes regenerate jobs', () => {
    expect(isRegenerateJob('REGENERATE')).toBe(true)
    expect(isRegenerateJob('GENERATE_NEXT')).toBe(false)
  })

  it('sanitizes raw 429 JSON and restores the console URL', () => {
    const raw =
      '未能按意见重新生成：模型接口返回 HTTP 429：{"error":{"code":"free_rate_limited","message":"Free model capacity is limited right now. Retry shortly, or add credits for higher, more stable limits: https://www.orcarouter.ai/consol。已保留原稿。可检查项目绑定的模型，或改用直接编辑。'
    const clean = sanitizeDisplayedNotice(raw)
    expect(clean).toContain('当前免费模型额度已满')
    expect(clean).toContain('https://www.orcarouter.ai/console')
    expect(clean).not.toContain('free_rate_limited')
    expect(clean).not.toContain('{"error"')
    expect(clean).not.toMatch(/orcarouter\.ai\/consol(?!e)/)
    expect(clean).toContain('已保留原稿')
  })
})
