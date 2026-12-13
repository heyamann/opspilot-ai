import { expect, type Page } from '@playwright/test'

export const DEMO = {
  admin: { email: 'admin@opspilot.dev', password: 'Admin!Demo2026' },
  engineer: { email: 'engineer@opspilot.dev', password: 'Engineer!Demo2026' },
  viewer: { email: 'viewer@opspilot.dev', password: 'Viewer!Demo2026' },
}

export async function login(page: Page, account = DEMO.admin) {
  await page.goto('/login')
  await page.getByLabel(/work email/i).fill(account.email)
  await page.getByLabel(/^password/i).fill(account.password)
  await page.getByRole('button', { name: /^sign in$/i }).click()
  await expect(page).toHaveURL(/\/$/)
  await expect(page.getByRole('heading', { name: /control center/i })).toBeVisible()
}

export async function signOut(page: Page) {
  await page.getByRole('button', { name: /sign out/i }).click()
  await expect(page).toHaveURL(/\/login$/)
}
