import { expect, test } from '@playwright/test'
import { DEMO, login, signOut } from './helpers'

test.describe('authentication and navigation', () => {
  test('an administrator can sign in, navigate and sign out', async ({ page }) => {
    await login(page, DEMO.admin)

    await page.getByRole('link', { name: /^services$/i }).click()
    await expect(page.getByRole('heading', { name: 'Monitored services', exact: true })).toBeVisible()

    await page.getByRole('link', { name: /^incidents$/i }).click()
    await expect(page.getByRole('heading', { name: 'Incidents', exact: true })).toBeVisible()

    await page.getByRole('link', { name: /audit logs/i }).click()
    await expect(page.getByRole('heading', { name: /audit trail/i })).toBeVisible()

    await signOut(page)
  })

  test('a viewer cannot reach the administrator audit page', async ({ page }) => {
    await login(page, DEMO.viewer)

    await page.goto('/audit')
    await expect(page.getByRole('heading', { name: /access restricted/i })).toBeVisible()

    await page.goto('/executions')
    await expect(page.getByRole('heading', { name: /access restricted/i })).toBeVisible()
  })

  test('invalid credentials are rejected with a readable error', async ({ page }) => {
    await page.goto('/login')
    await page.getByLabel(/work email/i).fill('nobody@opspilot.dev')
    await page.getByLabel(/^password/i).fill('WrongPassword!2026')
    await page.getByRole('button', { name: /^sign in$/i }).click()

    await expect(page.getByText(/invalid email or password/i)).toBeVisible()
    await expect(page).toHaveURL(/\/login$/)
  })
})
