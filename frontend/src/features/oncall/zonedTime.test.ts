import { formatInZone, isoToWallTime, wallTimeToIso } from './zonedTime'

describe('zoned wall times', () => {
  it('converts a wall time in a timezone to an instant', () => {
    expect(wallTimeToIso('2026-12-10T09:00', 'Europe/Berlin')).toBe('2026-12-10T08:00:00.000Z')
    expect(wallTimeToIso('2027-07-01T09:00', 'Europe/Berlin')).toBe('2027-07-01T07:00:00.000Z')
    expect(wallTimeToIso('2027-03-15T09:00', 'America/New_York')).toBe('2027-03-15T13:00:00.000Z')
    expect(wallTimeToIso('2026-12-10T09:00', 'UTC')).toBe('2026-12-10T09:00:00.000Z')
  })

  it('converts an instant to a wall time in a timezone', () => {
    expect(isoToWallTime('2026-12-10T08:00:00Z', 'Europe/Berlin')).toBe('2026-12-10T09:00')
    expect(isoToWallTime('2027-03-15T13:00:00Z', 'America/New_York')).toBe('2027-03-15T09:00')
  })

  it('formats an instant for display in a timezone', () => {
    expect(formatInZone('2026-12-07T08:00:00Z', 'Europe/Berlin')).toBe('Mon 7 Dec, 09:00')
  })
})
