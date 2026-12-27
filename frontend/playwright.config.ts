import { resolve } from 'node:path';
import { defineConfig, devices } from '@playwright/test';

const port = 18080;

// The fake AI from the backend tests; it always answers with the same jacket and offers.
const testClasses = resolve('../target/test-classes').replaceAll('\\', '/');
const fakeClaude = `java,-cp,${testClasses},com.clutterseller.ai.claudecode.FakeClaude,all`;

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
      `${process.platform === 'win32' ? '.\\mvnw.cmd' : './mvnw'} -q spring-boot:test-run -Dspring-boot.run.main-class=com.clutterseller.TestClutterSellerApplication` +
      ` -Dskip.npm -Dskip.installnodenpm "-Dspring-boot.run.arguments=--server.port=${port} --clutter.ai.enabled=true` +
      ` --clutter.ai.poll-interval=500ms --clutter.ai.claude-code.command=${fakeClaude}"`,
    cwd: '..',
    url: `http://localhost:${port}/actuator/health`,
    timeout: 120_000,
    gracefulShutdown: { signal: 'SIGTERM', timeout: 10_000 },
  },
});
