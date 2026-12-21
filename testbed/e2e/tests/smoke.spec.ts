import { expect, test } from '@playwright/test';

// Testbed beklentisi (Test Ortamı Tasarımı bölüm 4, S1): account değişirse 3 doğrudan, 3 dolaylı, hepsi KESIN.
// S3'ten önce de sonra da aynıdır, çünkü account'un etki zinciri #9 kenarından geçmez.
const DIRECT = ['channel-api', 'transfer', 'customer'];
const INDIRECT = ['fraud', 'ledger', 'notification'];

test('account seçilince 6 servis kesin etkilenen olarak boyanır', async ({ page }, testInfo) => {
  await page.goto('/');
  await expect(page.getByTestId('graph-summary')).toBeVisible({ timeout: 30_000 });

  await page.getByRole('button', { name: 'Kritiklik tablosu' }).click();
  const row = page.locator('tr[data-service="account"]');
  await row.focus();
  await row.press('Enter');

  const panel = page.getByRole('complementary', { name: 'Servis ayrıntıları' });
  const summary = panel.getByRole('region', { name: 'Etki özeti' });
  await expect(summary.getByText('6 kesin, 0 potansiyel etkilenen servis')).toBeVisible({ timeout: 15_000 });
  await expect(summary.getByText('Yüksek risk', { exact: true })).toBeVisible();

  const impacted = panel.getByRole('region', { name: 'Etkilenen servisler' }).getByRole('listitem');
  await expect(impacted).toHaveCount(6);
  for (const [services, badge] of [
    [DIRECT, 'Doğrudan'],
    [INDIRECT, 'Dolaylı'],
  ] as const) {
    for (const service of services) {
      const item = impacted.filter({ has: page.getByText(service, { exact: true }) });
      await expect(item, `${service} satırı`).toHaveCount(1);
      await expect(item.getByText(badge, { exact: true }), `${service} rozeti`).toBeVisible();
    }
  }
  await expect(impacted.getByText('Potansiyel', { exact: true })).toHaveCount(0);

  // Harita canvas'tır; boyama DOM'dan doğrulanmaz (G4 kararı). Görüntü rapora kanıt olarak eklenir.
  await page.getByRole('button', { name: 'Alt paneli kapat' }).click();
  // Panel kapanınca harita yeniden sığar; canvas çiziminin bittiğini bildiren bir DOM sinyali yok.
  await page.waitForTimeout(1_000);
  await testInfo.attach('harita-account', {
    body: await page.getByTestId('dependency-map').screenshot(),
    contentType: 'image/png',
  });
});
