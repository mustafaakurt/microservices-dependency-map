import { mkdirSync, writeFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { expect, test, type APIRequestContext, type Page } from '@playwright/test';

// Yedek plan için ekran görüntüleri ve kayıtlı API yanıtları (docs/demo.md "Yedek plan").
// İki aşamada çalışır: YEDEK_ASAMA=once (S3'ten önce) ve YEDEK_ASAMA=sonra (S3 ve Yenile'den sonra).
// Yalnızca yanıt gövdesi yazılır; istek veya yanıt başlıkları dosyaya girmez.
const IMG_DIR = resolve(__dirname, '../../../docs/demo/img');
const JSON_DIR = resolve(__dirname, '../../../docs/demo/yanitlar');
const phase = process.env.YEDEK_ASAMA;

// Bir toplama turunun bitmesi beklenebileceği için süre duman testinden uzundur.
test.describe.configure({ mode: 'serial', timeout: 300_000 });
test.skip(phase !== 'once' && phase !== 'sonra', 'YEDEK_ASAMA=once veya YEDEK_ASAMA=sonra verilmeli');

test.beforeAll(() => {
  mkdirSync(IMG_DIR, { recursive: true });
  mkdirSync(JSON_DIR, { recursive: true });
});

async function saveJson(request: APIRequestContext, path: string, file: string) {
  const response = await request.get(`api/v1/${path}`);
  expect(response.status(), path).toBe(200);
  writeFileSync(resolve(JSON_DIR, file), JSON.stringify(await response.json(), null, 2) + '\n', 'utf8');
}

async function openMap(page: Page) {
  await page.goto('/');
  await expect(page.getByTestId('graph-summary')).toBeVisible({ timeout: 30_000 });
}

async function selectFromTable(page: Page, service: string) {
  await page.getByRole('button', { name: 'Kritiklik tablosu' }).click();
  const row = page.locator(`tr[data-service="${service}"]`);
  await row.focus();
  await row.press('Enter');
  await page.getByRole('button', { name: 'Alt paneli kapat' }).click();
  const summary = page.getByRole('complementary', { name: 'Servis ayrıntıları' }).getByRole('region', { name: 'Etki özeti' });
  await expect(summary.getByText(/kesin, \d+ potansiyel/)).toBeVisible({ timeout: 15_000 });
}

async function shot(page: Page, file: string) {
  // Görüntü bir toplama turunun ya da yarım yüklenmiş panelin ortasına düşmesin.
  await expect(page.getByRole('button', { name: 'Yenile' })).toBeEnabled({ timeout: 120_000 });
  await expect(page.getByText(/yükleniyor/i)).toHaveCount(0, { timeout: 15_000 });
  // Canvas çiziminin ve panel geçişinin bittiğini bildiren bir DOM sinyali yok.
  await page.waitForTimeout(1_000);
  await page.screenshot({ path: resolve(IMG_DIR, file) });
}

test('S3 öncesi: harita, account, account balance ucu, notification', async ({ page, request }) => {
  test.skip(phase !== 'once');
  await saveJson(request, 'ingest/status', '01-ingest-status-s3-oncesi.json');
  await saveJson(request, 'graph', '02-graph-s3-oncesi.json');
  await saveJson(request, 'impact?service=account', '03-impact-account.json');
  await saveJson(
    request,
    `impact?service=account&endpoint=${encodeURIComponent('GET /accounts/{id}/balance')}`,
    '04-impact-account-balance.json',
  );
  await saveJson(request, 'impact?service=notification', '05-impact-notification-s3-oncesi.json');

  await openMap(page);
  await shot(page, '01-harita.png');

  await selectFromTable(page, 'account');
  await shot(page, '02-account.png');

  await page.getByRole('button', { name: /^GET \/accounts\/\{id\}\/balance,/ }).click();
  await expect(page.getByRole('button', { name: 'Servis seviyesine dön' })).toBeVisible();
  await shot(page, '03-account-balance-ucu.png');

  await openMap(page);
  await selectFromTable(page, 'notification');
  await shot(page, '04-notification-s3-oncesi.png');
});

test('S3 sonrası: notification, kritiklik tablosu, ekipler', async ({ page, request }) => {
  test.skip(phase !== 'sonra');
  await saveJson(request, 'ingest/status', '06-ingest-status-s3-sonrasi.json');
  await saveJson(request, 'graph', '07-graph-s3-sonrasi.json');
  await saveJson(request, 'impact?service=notification', '08-impact-notification-s3-sonrasi.json');
  await saveJson(request, 'criticality', '09-criticality.json');

  await openMap(page);
  await selectFromTable(page, 'notification');
  await shot(page, '05-notification-s3-sonrasi.png');

  await openMap(page);
  await page.keyboard.press('Escape');
  await page.getByRole('button', { name: 'Kritiklik tablosu' }).click();
  await expect(page.getByRole('table', { name: 'Kritiklik sıralaması' })).toBeVisible();
  await shot(page, '06-kritiklik-tablosu.png');

  await page.getByRole('tab', { name: 'Ekipler' }).click();
  await expect(page.getByRole('table', { name: 'Ekipler ve servisleri' })).toBeVisible();
  await shot(page, '07-ekipler.png');
});
