import { describe, expect, it } from 'vitest'
import { formatDuration, formatMs, initials, titleCase, truncate } from '../lib/format'

describe('formatting helpers', () => {
  it('formats durations', () => {
    expect(formatDuration(null)).toBe('—')
    expect(formatDuration(0.4)).toBe('<1m')
    expect(formatDuration(134)).toBe('2h 14m')
  })

  it('formats milliseconds as seconds when large', () => {
    expect(formatMs(420)).toBe('420 ms')
    expect(formatMs(1500)).toBe('1.50 s')
  })

  it('humanises enum values', () => {
    expect(titleCase('DATABASE_CONNECTION_EXHAUSTION')).toBe('Database Connection Exhaustion')
  })

  it('derives initials safely', () => {
    expect(initials('Maya Rodriguez')).toBe('MR')
    expect(initials(null)).toBe('··')
  })

  it('truncates long text', () => {
    expect(truncate('abcdefghij', 5)).toBe('abcd…')
  })
})
