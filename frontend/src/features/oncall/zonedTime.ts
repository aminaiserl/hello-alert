/** Helpers to show and enter times on the wall clock of a team timezone (not the browser's). */

function wallParts(epochMs: number, timeZone: string) {
  const parts = new Intl.DateTimeFormat('en-US', {
    timeZone,
    hourCycle: 'h23',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    second: '2-digit',
  }).formatToParts(new Date(epochMs))
  const get = (type: Intl.DateTimeFormatPartTypes) => Number(parts.find((p) => p.type === type)?.value)
  return {
    year: get('year'),
    month: get('month'),
    day: get('day'),
    hour: get('hour'),
    minute: get('minute'),
    second: get('second'),
  }
}

/** Wall time minus UTC, in milliseconds, at [epochMs]. */
function offsetAt(epochMs: number, timeZone: string) {
  const p = wallParts(epochMs, timeZone)
  const wallAsUtc = Date.UTC(p.year, p.month - 1, p.day, p.hour, p.minute, p.second)
  return wallAsUtc - Math.floor(epochMs / 1000) * 1000
}

/** `YYYY-MM-DDTHH:mm` on the wall clock of [timeZone] to an ISO instant. */
export function wallTimeToIso(wallTime: string, timeZone: string): string {
  const [date = '', time = '00:00'] = wallTime.split('T')
  const [year, month, day] = date.split('-').map(Number)
  const [hour, minute] = time.split(':').map(Number)
  const wallAsUtc = Date.UTC(year, month - 1, day, hour, minute)
  const guess = wallAsUtc - offsetAt(wallAsUtc, timeZone)
  return new Date(wallAsUtc - offsetAt(guess, timeZone)).toISOString()
}

const pad = (value: number) => String(value).padStart(2, '0')

/** An ISO instant to `YYYY-MM-DDTHH:mm` on the wall clock of [timeZone] (for datetime-local inputs). */
export function isoToWallTime(iso: string, timeZone: string): string {
  const p = wallParts(new Date(iso).getTime(), timeZone)
  return `${p.year}-${pad(p.month)}-${pad(p.day)}T${pad(p.hour)}:${pad(p.minute)}`
}

/** E.g. `Mon 7 Dec, 09:00` in [timeZone]. */
export function formatInZone(iso: string, timeZone: string): string {
  const parts = new Intl.DateTimeFormat('en-GB', {
    timeZone,
    weekday: 'short',
    day: 'numeric',
    month: 'short',
    hour: '2-digit',
    minute: '2-digit',
    hourCycle: 'h23',
  }).formatToParts(new Date(iso))
  const get = (type: Intl.DateTimeFormatPartTypes) => parts.find((p) => p.type === type)?.value ?? ''
  return `${get('weekday')} ${get('day')} ${get('month')}, ${get('hour')}:${get('minute')}`
}
