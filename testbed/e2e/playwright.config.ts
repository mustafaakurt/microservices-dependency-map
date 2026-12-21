import { defineConfig } from '@playwright/test';

// Adres ve isteğe bağlı basic auth kimliği ortamdan gelir; dizüstü ile demo sunucusu arasında yalnızca bunlar değişir.
// Parola hiçbir yere yazılmaz: trace, video ve HAR kapalı; raporlara yalnızca açıkça eklenen ekran görüntüleri girer.
const baseURL = process.env.DEMO_BASE_URL ?? 'http://localhost:8088';
const user = process.env.DEMO_USER;
const password = process.env.DEMO_PASSWORD;
const httpCredentials = user && password ? { username: user, password, send: 'always' as const } : undefined;

export default defineConfig({
  testDir: './tests',
  fullyParallel: false,
  workers: 1,
  retries: 0,
  timeout: 60_000,
  reporter: [['list'], ['html', { open: 'never' }]],
  use: {
    baseURL,
    httpCredentials,
    trace: 'off',
    video: 'off',
    screenshot: 'off',
    // F4 notu: demo ekranı %125 ölçekte tam ekran 1920x1080 ≈ 1536x864 CSS pikseli.
    viewport: { width: 1536, height: 864 },
    browserName: 'chromium',
  },
  projects: [
    { name: 'smoke', testMatch: /smoke\.spec\.ts/ },
    { name: 'yedek', testMatch: /yedek\.spec\.ts/ },
  ],
});
