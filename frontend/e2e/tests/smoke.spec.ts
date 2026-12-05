import { expect, type Page, test } from '@playwright/test'

const username = process.env.E2E_ADMIN_USERNAME ?? 'admin'
const password = process.env.E2E_ADMIN_PASSWORD ?? 'admin'

async function signIn(page: Page, secret: string) {
  await expect(page.getByText('Sign in to your on-call workspace')).toBeVisible()
  await page.getByLabel('Email').fill(username)
  await page.getByLabel('Password').fill(secret)
  await page.getByRole('button', { name: 'Sign in' }).click()
}

test('admin signs in and sees the app shell', async ({ page }) => {
  await page.goto('/')
  await signIn(page, password)

  await expect(page.getByRole('navigation', { name: 'Main' })).toBeVisible()
  await expect(page.getByRole('button', { name: 'Sign out' })).toBeVisible()
  await expect(page).toHaveURL(/\/alerts$/)
})

test('a deep link loads directly and returns there after sign-in', async ({ page }) => {
  const response = await page.goto('/services')
  expect(response?.status()).toBe(200)

  await signIn(page, password)

  await expect(page).toHaveURL(/\/services$/)
  await expect(page.getByRole('navigation', { name: 'Main' })).toBeVisible()
})

test('a wrong password is rejected', async ({ page }) => {
  await page.goto('/')
  await signIn(page, `${password}-wrong`)

  await expect(page.getByRole('alert')).toHaveText('Invalid email or password')
})
