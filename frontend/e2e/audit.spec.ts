import AxeBuilder from "@axe-core/playwright";
import { expect, test as base, type Page } from "@playwright/test";

import { admin, ana, FakeApi, hr, type AuditEntry } from "./fake-api";

const firefox =
  "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0";
const iphone =
  "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Mobile/15E148 Safari/604.1";

const entry = (
  id: number,
  values: Partial<AuditEntry> & Pick<AuditEntry, "type">,
): AuditEntry => ({
  id,
  createdAt: "2026-12-17T14:05:00Z",
  account: { id: 2, name: "Ana" },
  username: "ana.souza",
  detail: null,
  ip: "203.0.113.9",
  userAgent: firefox,
  ...values,
});

const test = base.extend<{ api: FakeApi }>({
  api: [
    async ({ page }, use) => {
      const api = new FakeApi();
      api.account = { ...admin };
      api.audit = [
        entry(6, { type: "ACCESS_DENIED", detail: "GET /api/v1/accounts" }),
        entry(5, {
          type: "BACKUP_RESTORE_FAILED",
          account: { id: 1, name: "admin" },
          username: "admin",
          detail: "PASSWORD",
          userAgent: iphone,
        }),
        entry(4, {
          type: "SPREADSHEET_EXPORTED",
          detail: "2027-01",
          createdAt: "2026-12-17T12:00:00Z",
        }),
        entry(3, {
          type: "LOGIN_FAILED",
          account: null,
          username: "nobody",
          userAgent: null,
          createdAt: "2026-12-16T22:30:00Z",
        }),
        entry(2, {
          type: "LOGIN_SUCCEEDED",
          createdAt: "2026-12-10T10:00:00Z",
        }),
      ];
      await api.install(page);
      await page.clock.setFixedTime("2026-12-17T15:00:00Z");
      await use(api);
    },
    { auto: true },
  ],
});

const panel = (page: Page, name: string) =>
  page
    .locator("section")
    .filter({ has: page.getByRole("heading", { level: 2, name }) });
const items = (page: Page, name: string) =>
  panel(page, name).getByRole("listitem");

test("o admin abre a auditoria na Gerência, por dia", async ({ page }) => {
  await page.goto("/admin");
  await page.getByRole("radio", { name: "Auditoria" }).click();
  await expect(page).toHaveURL("/admin?section=audit");
  await expect(page.getByRole("heading", { level: 1 })).toHaveText("Gerência");

  await expect(items(page, "Hoje")).toHaveText([
    /11:05Acesso negado · AnaGET \/api\/v1\/accounts203\.0\.113\.9 · Firefox no Windows/,
    /11:05Restauração recusada · adminsenha incorreta.*Safari no iPhone/,
    /09:00Planilha exportada · AnaEscala de janeiro de 2027/,
  ]);
  await expect(items(page, "Quarta-feira, 16 de dezembro")).toHaveText([
    /19:30Login errado · nobody \(sem conta\)203\.0\.113\.9 · Navegador não informado/,
  ]);
  await expect(items(page, "Quinta-feira, 10 de dezembro")).toHaveText([
    /Entrada · Ana/,
  ]);

  // A seção continua ao recarregar, e a outra volta pelo mesmo controle.
  await page.reload();
  await expect(items(page, "Hoje")).toHaveCount(3);
  await page.getByRole("radio", { name: "Equipe e escala" }).click();
  await expect(page).toHaveURL("/admin");
  await expect(
    page.getByRole("button", { name: "Adicionar conta" }),
  ).toBeVisible();
});

test("filtra por pessoa, tipo e período", async ({ page, api }) => {
  await page.goto("/admin?section=audit");
  await expect(items(page, "Hoje")).toHaveCount(3);

  await page.getByLabel("Pessoa").selectOption("Ana");
  await expect(items(page, "Hoje")).toHaveCount(2);
  await page.getByLabel("Tipo").selectOption("Planilha exportada");
  await expect(items(page, "Hoje")).toHaveText([/Planilha exportada/]);
  await page.getByLabel("Pessoa").selectOption("Todas as contas");
  await page.getByLabel("Tipo").selectOption("Todos os tipos");
  await page.getByLabel("De", { exact: true }).fill("2026-12-16");
  await page.getByLabel("Até", { exact: true }).fill("2026-12-16");
  await expect(items(page, "Quarta-feira, 16 de dezembro")).toHaveText([
    /Login errado/,
  ]);
  await expect(panel(page, "Hoje")).toHaveCount(0);
  expect(api.auditQueries).toEqual([
    "",
    "account=2",
    "account=2&type=SPREADSHEET_EXPORTED",
    "type=SPREADSHEET_EXPORTED",
    "",
    "from=2026-12-16",
    "from=2026-12-16&to=2026-12-16",
  ]);

  // Um período ao contrário não chega à API.
  await page.getByLabel("De", { exact: true }).fill("2026-12-17");
  await expect(
    page.getByText("O fim do período precisa ser depois do começo."),
  ).toBeVisible();
  expect(api.auditQueries).toHaveLength(7);

  await page.getByLabel("De", { exact: true }).fill("2026-11-01");
  await page.getByLabel("Até", { exact: true }).fill("2026-11-30");
  await expect(page.getByText("Nenhum registro encontrado.")).toBeVisible();
});

test("mostra os mais antigos aos poucos", async ({ page, api }) => {
  api.audit = Array.from({ length: 51 }, (_, index) =>
    entry(100 - index, { type: "LOGOUT" }),
  );
  await page.goto("/admin?section=audit");
  await expect(items(page, "Hoje")).toHaveCount(50);
  await page.getByRole("button", { name: "Mostrar mais antigos" }).click();
  await expect(items(page, "Hoje")).toHaveCount(51);
  await expect(page.getByText("Fim da auditoria.")).toBeVisible();
});

test("o RH também vê a auditoria; o funcionário, não", async ({
  page,
  api,
}) => {
  api.account = { ...hr };
  await page.goto("/admin?section=audit");
  await expect(items(page, "Hoje")).toHaveCount(3);

  api.account = { ...ana };
  await page.goto("/admin?section=audit");
  await expect(page).toHaveURL("/");
  expect(api.auditQueries).toEqual([""]);
});

for (const colorScheme of ["light", "dark"] as const) {
  test(`a auditoria cabe na tela e é acessível no tema ${colorScheme}`, async ({
    page,
  }) => {
    await page.emulateMedia({ colorScheme, reducedMotion: "reduce" });
    await page.goto("/admin?section=audit");
    await expect(items(page, "Hoje")).toHaveCount(3);
    const results = await new AxeBuilder({ page }).analyze();
    expect(results.violations).toEqual([]);
    const width = await page.evaluate(
      () => document.documentElement.scrollWidth,
    );
    expect(width).toBeLessThanOrEqual(page.viewportSize()!.width);
  });
}
