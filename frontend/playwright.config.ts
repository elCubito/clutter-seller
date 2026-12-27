import { defineConfig, devices } from '@playwright/test';

const port = 18080;

/** End-to-end tests of the built app with a real backend and a throwaway database. Build first: ./mvnw package */
export default defineConfig({
  testDir: 'e2e',
  // The tests share one database.
  workers: 1,
  forbidOnly: !!process.env['CI'],
  reporter: [['list'], ['html', { open: 'never' }]],
  use: {
    baseURL: `http://localhost:${port}`,
    // Same as in src/test/resources/config/application.yml.
    httpCredentials: { username: 'clutter', password: 'test-password' },
    locale: 'pl-PL',
    trace: 'retain-on-failure',
  },
  projects: [
    { name: 'phone', use: { ...devices['Pixel 7'] } },
    { name: 'pc', use: { ...devices['Desktop Chrome'] } },
  ],
  webServer: {
    command:
      `${process.platform === 'win32' ? '.\\mvnw.cmd' : './mvnw'} -q spring-boot:test-run` +
      ` -Dskip.npm -Dskip.installnodenpm -Dspring-boot.run.arguments=--server.port=${port}`,
    cwd: '..',
    url: `http://localhost:${port}/actuator/health`,
    timeout: 120_000,
    gracefulShutdown: { signal: 'SIGTERM', timeout: 10_000 },
  },
});
