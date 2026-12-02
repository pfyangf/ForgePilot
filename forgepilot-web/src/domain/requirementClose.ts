export function isClosedRequirement(status: string) {
  return status === '已关闭' || status === '已取消'
}

export function isReleasedRequirement(status: string) {
  return status === '已发布'
}

export function canCloseRequirement(status: string) {
  return Boolean(status) && !isReleasedRequirement(status) && !isClosedRequirement(status)
}

export function canReopenRequirement(status: string) {
  return isClosedRequirement(status)
}

export function closeDialogCopy(options: { activeTaskCount?: number; runningTaskCount?: number } = {}) {
  const lines = ['关闭后，这条需求将变为「已关闭」，不会再进入后续流水线环节。']
  if ((options.activeTaskCount || 0) > 0 || (options.runningTaskCount || 0) > 0) {
    lines.push(
      '将尝试取消尚未结束的编码任务（使用平台已有的取消能力）。若无法取消正在运行的任务，关闭后也不会再自动推进或自动合并。',
    )
  }
  return lines.join('')
}

export function reopenDialogCopy() {
  return '重新打开会回到关闭前的环节，不会自动开工、自动合并或自动进入下一环节。'
}
