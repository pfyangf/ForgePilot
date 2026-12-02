/** Notices returned after a model call that did not change the current draft. */
export function isFailureNotice(notice?: string | null) {
  if (!notice) return false
  return /未能|失败|已保留原稿|已保留当前画布|额度已满|请求过于频繁/.test(notice)
}

export function isRegenerateJob(jobType?: string | null) {
  return jobType === 'REGENERATE'
}

const ORCA_CONSOLE = 'https://www.orcarouter.ai/console'

/** Clean historical or raw model errors for display. Never dump JSON or truncate the console URL. */
export function sanitizeDisplayedNotice(notice?: string | null) {
  if (!notice) return ''
  const lower = notice.toLowerCase()
  const limited =
    lower.includes('http 429') ||
    lower.includes('free_rate_limited') ||
    lower.includes('free model capacity') ||
    lower.includes('too many requests') ||
    /"code"\s*:\s*"free_rate_limited"/.test(notice)
  if (limited) {
    const freeTier = lower.includes('free_rate_limited') || lower.includes('free model capacity') || lower.includes('add credits')
    const prefix = notice.match(/^(未能[^：:]+[：:])/)?.[1] || ''
    const suffix = notice.includes('已保留原稿')
      ? '已保留原稿。可检查项目绑定的模型，或改用直接编辑。'
      : notice.includes('已保留当前')
        ? '已保留当前画布和已有版本，可稍后重试。'
        : '可稍后重试，或改用直接编辑。'
    const body = freeTier
      ? '当前免费模型额度已满，请稍后重试，或为该模型账号充值以提高限额。不会自动扣费，也不会自动更换模型。'
      : '模型接口当前请求过于频繁，请稍后重试。不会自动更换模型。'
    return `${prefix}${body} 可前往 ${ORCA_CONSOLE} 查看或处理额度。${suffix}`.replace(/。{2,}/g, '。')
  }
  if (notice.includes('{"error"') || notice.includes("{'error'")) {
    return notice.replace(/\{["']error["'][\s\S]*$/, '模型接口返回了无法展示的错误详情，请稍后重试。')
  }
  return notice.replace(/https:\/\/www\.orcarouter\.ai\/consol(?!e)/g, ORCA_CONSOLE)
}
