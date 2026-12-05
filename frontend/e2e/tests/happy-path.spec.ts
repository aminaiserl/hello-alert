import { type Browser, expect, type Page, test } from '@playwright/test'

/**
 * The First Vertical Slice, end to end, against a stack running with the `dev` profile and no LLM:
 * report an alert → on-call responder is notified → acknowledge → create an incident → copilot fallback
 * step → record an outcome → postmortem draft from the timeline → two-person approval.
 * Titles are unique per run, so reruns against the same database work.
 */

const adminUsername = process.env.E2E_ADMIN_USERNAME ?? 'admin'
const adminPassword = process.env.E2E_ADMIN_PASSWORD ?? 'admin'

interface SeedUser {
  id: string
  email: string
  fullName: string
  role: 'OWNER' | 'RESPONDER' | 'REPORTER'
}

interface Seed {
  team: { id: string; name: string }
  password: string
  users: SeedUser[]
  services: { id: string; name: string }[]
  playbooks: { id: string; title: string; serviceIds: string[] }[]
  onCall: { userId: string; email: string; fullName: string }
}

let seed: Seed

test.beforeAll(async ({ playwright, baseURL }) => {
  const api = await playwright.request.newContext({
    baseURL,
    extraHTTPHeaders: {
      Authorization: `Basic ${Buffer.from(`${adminUsername}:${adminPassword}`).toString('base64')}`,
    },
  })
  const response = await api.post('/api/v1/dev/seed')
  expect(response.status(), 'The stack must run with the dev profile (see docs/LOCAL_DEVELOPMENT.md)').toBe(
    200,
  )
  seed = (await response.json()) as Seed
  await api.dispose()
})

async function signedIn(browser: Browser, email: string): Promise<Page> {
  const context = await browser.newContext()
  const page = await context.newPage()
  await page.goto('/')
  await page.getByLabel('Email').fill(email)
  await page.getByLabel('Password').fill(seed.password)
  await page.getByRole('button', { name: 'Sign in' }).click()
  await expect(page.getByRole('navigation', { name: 'Main' })).toBeVisible()
  return page
}

function userWithRole(role: SeedUser['role']): SeedUser {
  const user = seed.users.find((u) => u.role === role)
  if (!user) throw new Error(`The seed has no ${role}`)
  return user
}

test('an alert becomes an incident with a copilot step and an approved postmortem', async ({ browser }) => {
  test.setTimeout(300_000)
  const runId = `${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 6)}`
  const alertTitle = `Payments API returning 5xx errors (${runId})`
  const service = seed.services.find((s) => s.name === 'payments-api')!
  const playbook = seed.playbooks.find((p) => p.serviceIds.includes(service.id))!

  await test.step('a reporter reports an alert on a seeded service', async () => {
    const reporter = await signedIn(browser, userWithRole('REPORTER').email)
    await reporter.getByRole('button', { name: 'Report alert' }).click()
    const dialog = reporter.getByRole('dialog', { name: 'Report alert' })
    await dialog.getByLabel('Title').fill(alertTitle)
    await dialog.getByRole('combobox', { name: 'Service' }).fill(service.name)
    await dialog.getByRole('option', { name: new RegExp(service.name) }).click()
    await dialog.getByRole('radio', { name: /SEV2/ }).check()
    await dialog
      .getByLabel('Description')
      .fill(
        'Card payments fail with HTTP 502 and 503 errors since the last deploy; checkout error rate is 30%.',
      )
    await dialog.getByRole('button', { name: 'Report' }).click()
    await expect(reporter.getByText(`Alert reported to ${seed.team.name}`)).toBeVisible()
    await reporter.context().close()
  })

  const responder = await signedIn(browser, seed.onCall.email)
  let incidentUrl = ''

  await test.step('the on-call responder sees it in the notification bell and acknowledges it', async () => {
    const bell = responder.getByRole('button', { name: /^Notifications, \d+ unread$/ })
    await expect(bell).toBeVisible({ timeout: 30_000 })
    await bell.click()
    await responder.getByRole('button', { name: new RegExp(escapeRegExp(alertTitle)) }).click()
    await expect(responder.getByRole('heading', { name: alertTitle })).toBeVisible()
    await responder.getByRole('button', { name: 'Acknowledge' }).click()
    await expect(responder.getByText(`Acknowledged by ${seed.onCall.fullName}`)).toBeVisible()
  })

  await test.step('the responder creates an incident from the alert', async () => {
    await responder.getByRole('button', { name: 'Create incident' }).click()
    await expect(responder).toHaveURL(/\/incidents\/[0-9a-f-]{36}$/)
    await expect(responder.getByRole('heading', { name: new RegExp(escapeRegExp(alertTitle)) })).toBeVisible()
    incidentUrl = new URL(responder.url()).pathname
  })

  await test.step('the copilot falls back to a seeded playbook step and the responder records it as run', async () => {
    const copilot = responder.getByRole('region', { name: 'Copilot' })
    await copilot.getByRole('button', { name: 'Suggest next steps' }).click()
    await expect(copilot.getByText(/The AI model is unavailable/)).toBeVisible()
    const step = copilot.getByRole('article', { name: /^Step 1: / })
    await expect(
      step.getByRole('link', { name: new RegExp(`^${escapeRegExp(playbook.title)} › `) }),
    ).toBeVisible()
    await expect(step.getByText(/^(kubectl|psql) .*<[a-z_]+>/).first()).toBeVisible()
    await step.getByRole('button', { name: 'Ran' }).click()
    const dialog = responder.getByRole('dialog')
    await dialog.getByLabel('Note (optional)').fill('No pods restarting.')
    await dialog.getByRole('button', { name: 'Save outcome' }).click()
    await expect(step.getByText(`Ran by ${seed.onCall.fullName}`)).toBeVisible()
  })

  const stepSummary = /Copilot step ran: /

  await test.step('the incident timeline shows the copilot step', async () => {
    await expect(responder.getByRole('list', { name: 'Timeline' }).getByText(stepSummary)).toBeVisible()
  })

  await test.step('the postmortem draft fills its timeline section in the background', async () => {
    const postmortem = responder.getByRole('region', { name: 'Postmortem' })
    // The panel refetches the draft every 10 s, so wait instead of reloading: on a loaded machine a reload's
    // request chain (me → incident → postmortem) can take longer than any short per-attempt window.
    await expect(postmortem.getByRole('region', { name: 'Timeline' }).getByText(stepSummary)).toBeVisible({
      timeout: 90_000,
    })
    await expect(postmortem.getByText(/^Draft · version \d+/)).toBeVisible()
  })

  await test.step('the responder approves, then the owner', async () => {
    const postmortem = responder.getByRole('region', { name: 'Postmortem' })
    await postmortem.getByRole('button', { name: /^Approve version \d+$/ }).click()
    await expect(
      postmortem.getByRole('region', { name: 'Approval' }).getByText(`${seed.onCall.fullName} approved as`),
    ).toBeVisible()

    const owner = await signedIn(browser, userWithRole('OWNER').email)
    await owner.goto(incidentUrl)
    const ownersView = owner.getByRole('region', { name: 'Postmortem' })
    await ownersView.getByRole('button', { name: /^Approve version \d+$/ }).click()
    await expect(ownersView.getByText(/^Approved · version \d+/)).toBeVisible()
    await owner.context().close()
  })

  await responder.context().close()
})

function escapeRegExp(text: string): string {
  return text.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')
}
