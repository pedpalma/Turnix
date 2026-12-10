import AxeBuilder from "@axe-core/playwright";
import { expect, test as base, type Page } from "@playwright/test";

import { admin, ana, FakeApi } from "./fake-api";

const count = (
  employeeId: number,
  name: string,
  weekends: number,
  holidays: number,
  doubleOffs: number,
) => ({ employeeId, name, weekends, holidays, doubleOffs });

const test = base.extend<{ api: FakeApi }>({
  api: [
    async ({ page }, use) => {
      const api = new FakeApi();
      api.account = { ...ana };
      api.months = [
        { month: "2026-11", status: "PUBLISHED" },
        { month: "2026-12", status: "PUBLISHED" },
      ];
      api.counts = {
        "2026-11": [count(2, "Ana", 1, 0, 3), count(3, "Bia", 3, 1, 1)],
        "2026-12": [count(2, "Ana", 2, 1, 1), count(3, "Bia", 2, 0, 2)],
      };
      await api.install(page);
      // Guarda o que foi copiado: o WebKit não dá acesso à área de transferência nos testes.
      await page.addInitScript(() => {
        Object.defineProperty(navigator, "clipboard", {
          value: {
            writeText: async (text: string) => {
              (window as unknown as { copied: string }).copied = text;
            },
          },
        });
      });
      // Quinta-feira.
      await page.clock.setFixedTime("2026-12-17T15:00:00Z");
      await use(api);
    },
    { auto: true },
  ],
});

const countPanel = (page: Page) =>
  page.getByRole("region", { name: /^Contagem/ });
const calendarPanel = (page: Page) =>
  page.getByRole("region", { name: "Escala no seu calendário" });

test("a contagem abre no mês atual e deixa escolher outro", async ({
  page,
}) => {
  await page.goto("/account");
  const panel = countPanel(page);
  await expect(panel).toHaveAccessibleName("Contagem de dezembro de 2026");
  const rows = panel.getByRole("row");
  await expect(rows).toHaveCount(3);
  await expect(rows.nth(1)).toHaveAccessibleName("Ana (você) 2 1 1");
  await expect(rows.nth(1)).toHaveAttribute("aria-current", "true");
  await expect(rows.nth(2)).toHaveAccessibleName("Bia 2 0 2");

  await panel.getByLabel("Mês da contagem").selectOption("2026-11");
  await expect(panel).toHaveAccessibleName("Contagem de novembro de 2026");
  await expect(rows.nth(2)).toHaveAccessibleName("Bia 3 1 1");
});

test("sem mês publicado, a contagem diz isso", async ({ page, api }) => {
  api.months = [];
  await page.goto("/account");
  await expect(countPanel(page)).toContainText(
    "Nenhum mês foi publicado ainda.",
  );
  await expect(countPanel(page).getByRole("combobox")).toHaveCount(0);
});

test("cria, copia e troca o link do calendário", async ({ page, api }) => {
  await page.goto("/account");
  const panel = calendarPanel(page);
  await panel.getByRole("button", { name: "Criar link" }).click();

  const origin = new URL(page.url()).origin;
  const url = panel.getByLabel("Link do calendário");
  await expect(url).toHaveValue(`${origin}/api/v1/calendar/token-1.ics`);
  await expect(
    panel.getByRole("link", { name: "Abrir no calendário" }),
  ).toHaveAttribute(
    "href",
    `${origin.replace(/^http/, "webcal")}/api/v1/calendar/token-1.ics`,
  );
  await panel.getByRole("button", { name: "Copiar link" }).click();
  await expect(page.getByText("Link copiado.")).toBeVisible();
  expect(
    await page.evaluate(() => (window as unknown as { copied: string }).copied),
  ).toBe(`${origin}/api/v1/calendar/token-1.ics`);

  await panel.getByRole("button", { name: "Gerar outro link" }).click();
  const dialog = page.getByRole("dialog", { name: "Gerar outro link?" });
  await dialog.getByRole("button", { name: "Cancelar" }).click();
  await expect(dialog).toBeHidden();
  await expect(url).toHaveValue(`${origin}/api/v1/calendar/token-1.ics`);

  await panel.getByRole("button", { name: "Gerar outro link" }).click();
  await dialog.getByRole("button", { name: "Gerar link" }).click();
  await expect(dialog).toBeHidden();
  await expect(
    page.getByText("Link novo gerado. Use-o no lugar do anterior."),
  ).toBeVisible();
  await expect(url).toHaveValue(`${origin}/api/v1/calendar/token-2.ics`);
  expect(
    api.writes.filter(({ path }) => path === "/calendar/link"),
  ).toHaveLength(2);
});

test("o admin não tem link do calendário", async ({ page, api }) => {
  api.account = { ...admin };
  await page.goto("/account");
  await expect(countPanel(page)).toHaveAccessibleName(
    "Contagem de dezembro de 2026",
  );
  await expect(calendarPanel(page)).toHaveCount(0);
});

test("mostra a versão do sistema", async ({ page }) => {
  await page.goto("/account");
  await expect(page.getByText(/^\S.* v1\.2\.3$/)).toBeVisible();
});

for (const colorScheme of ["light", "dark"] as const) {
  test(`a conta cabe na tela e é acessível no tema ${colorScheme === "light" ? "claro" : "escuro"}`, async ({
    page,
    api,
  }) => {
    await page.emulateMedia({ colorScheme, reducedMotion: "reduce" });
    api.calendarPath = "/api/v1/calendar/token-1.ics";
    await page.goto("/account");
    await expect(countPanel(page).getByRole("row")).toHaveCount(3);
    await expect(
      calendarPanel(page).getByLabel("Link do calendário"),
    ).toBeVisible();
    const { violations } = await new AxeBuilder({ page }).analyze();
    expect(violations).toEqual([]);
    expect(
      await page.evaluate(
        () =>
          document.documentElement.scrollWidth <=
          document.documentElement.clientWidth,
      ),
    ).toBe(true);
  });
}
