import { defineConfig, devices } from '@playwright/test'

/**
 * End-to-end tests expect the backend (http://localhost:8080) and the Vite dev
 * server (http://127.0.0.1:5173) to be running against a freshly seeded
 * PostgreSQL database. See README.md → End-to-end tests.
 */
export default defineConfig({
  testDir: './e2e',
  fullyParallel: false,
  workers: 1,
  timeout: 45_000,
  expect: { timeout: 10_000 },
  reporter: [['list']],
  use: {
    ...devices['Desktop Chrome'],
    baseURL: process.env.PLAYWRIGHT_BASE_URL ?? 'http://127.0.0.1:5173',
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
  },
})
