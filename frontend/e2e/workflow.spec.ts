import { expect, test } from '@playwright/test'
import { DEMO, login, signOut } from './helpers'

/**
 * These tests mutate the seeded demonstration database: they open an incident
 * and approve a pending request. Reset with `docker compose down -v && docker
 * compose up -d` before re-running the suite.
 */
test.describe('incident, investigation and approval lifecycle', () => {
  test('engineer opens an incident and runs an investigation', async ({ page }) => {
    await login(page, DEMO.engineer)

    await page.getByRole('link', { name: /^incidents$/i }).click()
    await page.getByRole('button', { name: /open incident/i }).first().click()

    const title = `E2E database saturation ${Date.now()}`
    const dialog = page.getByRole('dialog')
    await dialog.getByLabel('Title').fill(title)
    await dialog
      .getByLabel('Description')
      .fill('Connection pool saturation observed while replaying peak checkout traffic in the simulated environment.')
    await dialog.locator('#incident-severity').selectOption('HIGH')
    await dialog.getByRole('button', { name: /^open incident$/i }).click()

    await expect(page.getByRole('heading', { name: title })).toBeVisible()
    await page.getByRole('button', { name: /run investigation/i }).click()

    await expect(page.getByRole('heading', { name: /evidence, not guesses/i })).toBeVisible()
    await expect(page.getByRole('heading', { name: /hypotheses/i })).toBeVisible()
  })

  test('a seeded incident investigation can request approval', async ({ page }) => {
    await login(page, DEMO.engineer)

    await page.goto('/investigations?id=1')
    await expect(page.getByRole('heading', { name: /evidence, not guesses/i })).toBeVisible()
    await expect(page.getByRole('heading', { name: /recommended remediation/i })).toBeVisible({
      timeout: 15_000,
    })

    const requestButtons = page.getByRole('button', { name: /request approval/i })
    await expect(requestButtons.first()).toBeVisible({ timeout: 15_000 })
    await requestButtons.first().click()
    await page.getByLabel(/justification/i).fill('E2E verification of the independent approval workflow.')
    await page.getByRole('button', { name: /submit request/i }).click()

    await expect(page.getByText(/approval requested/i)).toBeVisible()
  })

  test('an administrator approves a pending request and the audit trail records it', async ({ page }) => {
    await login(page, DEMO.admin)

    await page.getByRole('link', { name: /approval center/i }).click()
    await expect(page.getByRole('heading', { name: /human decisions, recorded/i })).toBeVisible()
    const rows = page.locator('table.data-table tbody tr')
    await expect(rows.first()).toBeVisible({ timeout: 15_000 })

    await rows.first().click()
    const approve = page.getByRole('button', { name: /approve and execute/i })
    await expect(approve).toBeVisible({ timeout: 10_000 })

    await page.getByPlaceholder(/decision note/i).fill('Approved during end-to-end verification.')
    await approve.click()
    await expect(page.getByText(/approval recorded/i)).toBeVisible()

    await page.getByRole('button', { name: /close/i }).first().click()
    await page.getByRole('link', { name: /audit logs/i }).click()
    await expect(page.getByText(/approval approved/i).first()).toBeVisible()

    await signOut(page)
  })
})
