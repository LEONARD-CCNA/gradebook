const { defineConfig } = require('@playwright/test');

module.exports = defineConfig({
  testDir: '.',
  workers: 1,
  use: { baseURL: 'http://localhost:8095', channel: 'chrome', viewport: { width: 1280, height: 860 } },
  webServer: {
    command: 'java -jar target/gradebook.jar --spring.profiles.active=demo --server.port=8095',
    cwd: '..',
    url: 'http://localhost:8095/sign-in',
    timeout: 90_000,
  },
});
