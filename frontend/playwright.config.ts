import { defineConfig, devices } from "@playwright/test";

const host = "127.0.0.1";
// Longe das portas do desenvolvimento, para os testes rodarem com o sistema no ar.
const port = 3900;
const apiPort = 3901;

export default defineConfig({
  testDir: "./e2e",
  forbidOnly: Boolean(process.env.CI),
  fullyParallel: true,
  reporter: process.env.CI ? [["list"], ["html", { open: "never" }]] : "list",
  use: {
    baseURL: `http://${host}:${port}`,
    locale: "pt-BR",
    trace: "retain-on-failure",
  },
  projects: [
    { name: "desktop", use: devices["Desktop Chrome"] },
    { name: "iphone", use: devices["iPhone 15"] },
    {
      name: "small-phone",
      use: { ...devices["Pixel 7"], viewport: { width: 344, height: 740 } },
    },
  ],
  webServer: [
    {
      command: "node e2e/echo-server.mjs",
      env: { PORT: String(apiPort) },
      url: `http://${host}:${apiPort}`,
    },
    {
      command: "npm run build && npm start",
      env: {
        API_URL: `http://${host}:${apiPort}`,
        ENABLE_CATALOG: "true",
        NEXT_PUBLIC_APP_VERSION: "v1.2.3",
        HOSTNAME: host,
        PORT: String(port),
      },
      url: `http://${host}:${port}/healthz`,
      timeout: 120_000,
    },
  ],
});
