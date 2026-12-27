import { defineConfig } from '@playwright/test';

/** Tests of the built extension in Chromium. Build first: npm run build */
export default defineConfig({
  testDir: 'e2e',
  forbidOnly: !!process.env['CI'],
  reporter: [['list'], ['html', { open: 'never' }]],
  fullyParallel: true,
  workers: 3,
});
