import { defineConfig } from '@playwright/test'

// Runs the built page against the real backend. Each test starts its own backend, so build both first:
// see "Test it" in README.md.
export default defineConfig({
  testDir: 'e2e',
  // Vitest runs the *.test.js files.
  testMatch: '*.e2e.js',
  fullyParallel: true,
  forbidOnly: true,
  timeout: 60_000,
  // Starting a backend is slow on a busy computer; nothing on the page itself should be.
  expect: { timeout: 10_000 },
  reporter: 'list',
})
