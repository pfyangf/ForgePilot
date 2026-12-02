/** Notices returned after a model call that did not change the current draft. */
export function isFailureNotice(notice?: string | null) {
  if (!notice) return false
  return /未能|失败|已保留原稿|已保留当前画布|额度已满|请求过于频繁/.test(notice)
}

export function isRegenerateJob(jobType?: string | null) {
  return jobType === 'REGENERATE'
}
