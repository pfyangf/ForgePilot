import { describe, expect, it } from 'vitest'
import {
  GENERATION_TIMEOUT_MS,
  isGenerationInProgress,
  isNodeActionLocked,
  generationDeadlineMs,
  msUntilGenerationDeadline,
  shouldRefreshForGenerationTimeout,
} from './generationLock'

describe('generationLock', () => {
  it('locks node actions while a job is pending or running, but not after success or failure', () => {
    expect(isGenerationInProgress('PENDING')).toBe(true)
    expect(isGenerationInProgress('RUNNING')).toBe(true)
    expect(isGenerationInProgress('FAILED')).toBe(false)
    expect(isGenerationInProgress('SUCCEEDED')).toBe(false)
    expect(isNodeActionLocked({ generationStatus: 'RUNNING' })).toBe(true)
    expect(isNodeActionLocked({ generationStatus: 'FAILED', localBusy: false })).toBe(false)
    expect(isNodeActionLocked({ generationStatus: 'SUCCEEDED', localBusy: true })).toBe(true)
  })

  it('prefers the server timeoutAt and falls back to started or created time plus 15 minutes', () => {
    const now = Date.parse('2026-12-03T12:00:00.000Z')
    expect(
      generationDeadlineMs({
        status: 'RUNNING',
        timeoutAt: '2026-12-03T12:15:00.000Z',
        startedAt: '2026-12-03T11:00:00.000Z',
      }),
    ).toBe(Date.parse('2026-12-03T12:15:00.000Z'))
    expect(
      generationDeadlineMs({
        status: 'PENDING',
        createdAt: '2026-12-03T11:45:00.000Z',
      }),
    ).toBe(Date.parse('2026-12-03T11:45:00.000Z') + GENERATION_TIMEOUT_MS)
    expect(msUntilGenerationDeadline({ status: 'RUNNING', timeoutAt: '2026-12-03T12:15:00.000Z' }, now)).toBe(15 * 60 * 1000)
    expect(shouldRefreshForGenerationTimeout({ status: 'RUNNING', timeoutAt: '2026-12-03T12:00:00.000Z' }, now)).toBe(true)
    expect(shouldRefreshForGenerationTimeout({ status: 'RUNNING', timeoutAt: '2026-12-03T12:15:00.000Z' }, now)).toBe(false)
    expect(shouldRefreshForGenerationTimeout({ status: 'FAILED', timeoutAt: '2026-12-03T11:00:00.000Z' }, now)).toBe(false)
  })
})
