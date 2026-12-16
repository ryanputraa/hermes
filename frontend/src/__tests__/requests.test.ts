import { describe, expect, it } from 'vitest'
import { keepNewest, mergeRequests } from '../lib/requests'
import { summary } from './fixtures'

describe('request list merging', () => {
  it('adds new ids, replaces known ones and keeps newest first', () => {
    const list = [summary(5), summary(3)]
    const merged = mergeRequests(list, [summary(4), summary(5, { signatureStatus: 'INVALID' }), summary(6)])
    expect(merged.map((r) => r.id)).toEqual([6, 5, 4, 3])
    expect(merged[1]!.signatureStatus).toBe('INVALID')
  })

  it('returns the same list when nothing comes in', () => {
    const list = [summary(1)]
    expect(mergeRequests(list, [])).toBe(list)
  })

  it('drops what is past the limit', () => {
    expect(keepNewest([summary(3), summary(2), summary(1)], 2).map((r) => r.id)).toEqual([3, 2])
  })
})
