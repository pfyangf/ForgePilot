/** Align with forgepilot.workers.artifact-generation.stale-ms (15 minutes). */
export const GENERATION_TIMEOUT_MS = 15 * 60 * 1000

/** Wait for the board read path / worker to expire the job before showing the failure. */
export const GENERATION_TIMEOUT_GRACE_MS = 30 * 1000

/**
 * Synchronous revise / first-draft generate may call the model twice (90s each).
 * Keep this above the server HTTP timeout so the UI does not unlock first.
 */
export const SYNC_GENERATION_TIMEOUT_MS = 4 * 60 * 1000

export const SYNC_GENERATION_TIMEOUT_MESSAGE = '请求超时，请稍后重试。已停止等待，不会自动再次提交。'

export type GenerationTimeInfo = {
  status?: string | null
  createdAt?: string | null
  startedAt?: string | null
  timeoutAt?: string | null
}

export function isGenerationInProgress(status?: string | null) {
  return status === 'PENDING' || status === 'RUNNING'
}

export function isNodeActionLocked(options: { generationStatus?: string | null; localBusy?: boolean }) {
  return Boolean(options.localBusy) || isGenerationInProgress(options.generationStatus)
}

export function generationDeadlineMs(generation?: GenerationTimeInfo | null): number | null {
  if (!generation || !isGenerationInProgress(generation.status)) return null
  if (generation.timeoutAt) {
    const parsed = Date.parse(generation.timeoutAt)
    return Number.isFinite(parsed) ? parsed : null
  }
  const start = generation.startedAt || generation.createdAt
  if (!start) return null
  const parsed = Date.parse(start)
  return Number.isFinite(parsed) ? parsed + GENERATION_TIMEOUT_MS : null
}

export function msUntilGenerationDeadline(generation?: GenerationTimeInfo | null, now = Date.now()) {
  const deadline = generationDeadlineMs(generation)
  if (deadline == null) return null
  return deadline - now
}

/** True when the server should already have marked the job failed; refresh instead of unlocking locally. */
export function shouldRefreshForGenerationTimeout(generation?: GenerationTimeInfo | null, now = Date.now()) {
  const remaining = msUntilGenerationDeadline(generation, now)
  return remaining != null && remaining <= 0
}
