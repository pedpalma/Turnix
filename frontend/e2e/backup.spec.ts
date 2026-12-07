import AxeBuilder from "@axe-core/playwright";
import { expect, test as base, type Page } from "@playwright/test";

import { admin, backupFile, FakeApi } from "./fake-api";

const test = base.extend<{ api: FakeApi }>({
  api: [
    async ({ page }, use) => {
      const api = new FakeApi();
      api.account = { ...admin };
      await api.install(page);
      await page.goto("/admin");
      await use(api);
    },
    { auto: true },
  ],
});

const button = (page: Page, name: string) =>
  page.getByRole("button", { name, exact: true });
const dialog = (page: Page) =>
  page.getByRole("dialog", { name: "Restaurar backup?" });
const valid = {
  name: "escala-backup-2026-12-17-1200.sql",
  mimeType: "application/sql",
  buffer: Buffer.from(backupFile),
};

function choose(page: Page, file: typeof valid) {
  return page.getByLabel("Escolher arquivo").setInputFiles(file);
}

test("baixa um backup", async ({ page }) => {
  const download = page.waitForEvent("download");
  await button(page, "Baixar backup").click();
  expect((await download).suggestedFilename()).toBe(
    "escala-backup-2026-12-17-1200.sql",
  );
  await expect(page.getByText("Backup baixado.")).toBeVisible();
});

test("confere o arquivo antes de liberar a restauração", async ({
  page,
  api,
}) => {
  api.backupValid = false;
  await choose(page, { ...valid, buffer: Buffer.from("outro arquivo") });
  await expect(
    page.getByText(
      "Este arquivo não é um backup válido ou foi alterado. Nada mudou no sistema.",
    ),
  ).toBeVisible();
  await expect(button(page, "Restaurar este backup")).toHaveCount(0);

  api.backupValid = true;
  await choose(page, valid);
  await expect(page.getByText("Arquivo conferido")).toBeVisible();
  await expect(
    page.getByText("Gerado em 17 de dezembro de 2026, às 12:00"),
  ).toBeVisible();
  await expect(
    page.getByText("3 contas, 1 mês e 12 registros no histórico"),
  ).toBeVisible();
  await expect(page.getByText("não é um backup válido")).toHaveCount(0);
});

test("recusa um arquivo grande demais sem enviá-lo", async ({ page, api }) => {
  await choose(page, { ...valid, buffer: Buffer.alloc(8 * 1024 * 1024 + 1) });
  await expect(
    page.getByText(
      "O arquivo passa de 8 MB e não pode ser um backup do sistema.",
    ),
  ).toBeVisible();
  expect(api.backupForms).toEqual([]);
});

test("restaura com a senha de quem pede e leva ao login", async ({
  page,
  api,
}) => {
  api.restoreErrors = [
    { password: "Informe a sua senha." },
    { password: "A senha está incorreta." },
  ];
  await choose(page, valid);
  await button(page, "Restaurar este backup").click();
  await expect(dialog(page)).toContainText("o que mudou depois dele se perde");

  await button(page, "Restaurar").click();
  await expect(dialog(page)).toContainText("Informe a sua senha.");
  await page.getByLabel("Sua senha", { exact: true }).fill("senha-errada");
  await button(page, "Restaurar").click();
  await expect(dialog(page)).toContainText("A senha está incorreta.");
  await expect(page.getByLabel("Sua senha", { exact: true })).toBeFocused();

  await page.getByLabel("Sua senha", { exact: true }).fill(api.password);
  await button(page, "Restaurar").click();
  await expect(page).toHaveURL(/\/login$/);
  // O arquivo conferido e a senha vão juntos.
  const form = api.backupForms.at(-1);
  expect(form).toContain(`filename="${valid.name}"`);
  expect(form).toContain(`name="password"\r\n\r\n${api.password}\r\n`);
  await expect(
    page.getByText("Backup restaurado. Entre de novo."),
  ).toBeVisible();
});

test("cancelar a restauração não muda nada", async ({ page, api }) => {
  await choose(page, valid);
  await button(page, "Restaurar este backup").click();
  await button(page, "Cancelar").click();
  await expect(dialog(page)).toHaveCount(0);
  await expect(button(page, "Restaurar este backup")).toBeFocused();
  expect(api.writes.filter(({ path }) => path === "/backups/restore")).toEqual(
    [],
  );
});

for (const colorScheme of ["light", "dark"] as const) {
  test(`o painel e a janela são acessíveis e cabem na tela, no tema ${colorScheme}`, async ({
    page,
  }) => {
    await page.emulateMedia({ colorScheme, reducedMotion: "reduce" });
    await choose(page, valid);
    await expect(page.getByText("Arquivo conferido")).toBeVisible();
    await check(page);
    await button(page, "Restaurar este backup").click();
    await expect(dialog(page)).toBeVisible();
    await check(page);
  });
}

async function check(page: Page) {
  const { violations } = await new AxeBuilder({ page }).analyze();
  expect(violations).toEqual([]);
  const overflow = await page.evaluate(
    () => document.documentElement.scrollWidth - window.innerWidth,
  );
  expect(overflow).toBeLessThanOrEqual(0);
}
