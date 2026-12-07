import AxeBuilder from "@axe-core/playwright";
import { expect, test as base, type Page } from "@playwright/test";

import { admin, ana, FakeApi, type ChangeEntry } from "./fake-api";

const chief = { id: 1, name: "admin" };
const other = { id: 9, name: "chefe" };

type Item = ChangeEntry["items"][number];

const item = (field: string, values: Partial<Item>): Item => ({
  field,
  person: null,
  firstDate: null,
  lastDate: null,
  oldValue: null,
  newValue: null,
  ...values,
});

const onDay = (date: string) => ({ firstDate: date, lastDate: date });

const entry = (
  id: number,
  createdAt: string,
  action: string,
  values: Partial<ChangeEntry> = {},
): ChangeEntry => ({
  id,
  createdAt,
  author: chief,
  action,
  target: null,
  items: [],
  ...values,
});

const holiday = entry(6, "2026-12-17T14:05:00Z", "HOLIDAY_ADDED", {
  items: [
    item("HOLIDAY", { ...onDay("2026-12-22"), newValue: "Recesso" }),
    ...["Ana", "Bia", "Caio"].map((person) =>
      item("STATUS", {
        ...onDay("2026-12-22"),
        person,
        oldValue: "WORK",
        newValue: "OFF",
      }),
    ),
  ],
});

/** Uma semana para cada pessoa, a partir de 21 de dezembro. */
const onCall = entry(5, "2026-12-17T13:00:00Z", "ON_CALL_CHANGED", {
  items: [
    ["2026-12-21", "2026-12-27", null, "Bia"],
    ["2026-12-28", "2027-01-03", "Bia", "Ana"],
    ["2027-01-04", "2027-01-10", "Ana", "Bia"],
    ["2027-01-11", "2027-01-17", "Bia", "Ana"],
    ["2027-01-18", "2027-01-24", "Ana", "Bia"],
    ["2027-01-25", "2027-01-31", "Bia", "Ana"],
  ].map(([firstDate, lastDate, oldValue, newValue]) =>
    item("ON_CALL", { firstDate, lastDate, oldValue, newValue }),
  ),
});

const test = base.extend<{ api: FakeApi }>({
  api: [
    async ({ page }, use) => {
      const api = new FakeApi();
      api.account = { ...admin };
      api.changes = [
        holiday,
        onCall,
        // Em São Paulo, ainda é dia 16.
        entry(4, "2026-12-17T01:30:00Z", "ACCOUNT_UPDATED", {
          author: other,
          target: "Ana",
          items: [item("NAME", { oldValue: "Aninha", newValue: "Ana" })],
        }),
        entry(3, "2026-12-16T12:00:00Z", "EMPLOYEE_LEFT", {
          items: [
            item("LEFT", {
              person: "Davi",
              firstDate: "2026-12-17",
              lastDate: "2026-12-31",
            }),
          ],
        }),
        entry(2, "2026-12-16T11:00:00Z", "MONTH_PUBLISHED", {
          items: [
            item("MONTH", {
              ...onDay("2026-12-01"),
              oldValue: "DRAFT",
              newValue: "PUBLISHED",
            }),
          ],
        }),
        entry(1, "2025-12-30T11:00:00Z", "ACCOUNT_CREATED", {
          author: null,
          target: "admin",
          items: [item("USERNAME", { newValue: "admin" })],
        }),
      ];
      await api.install(page);
      // Quinta-feira.
      await page.clock.setFixedTime("2026-12-17T15:00:00Z");
      await use(api);
    },
    { auto: true },
  ],
});

const day = (page: Page, name: string) =>
  page.getByRole("region", { name, exact: true });
const button = (page: Page, name: string) =>
  page.getByRole("button", { name, exact: true });

test("mostra quem mudou, quando e o antes e depois, por dia", async ({
  page,
}) => {
  await page.goto("/history");
  await expect(page).toHaveTitle(/Histórico/);
  const today = day(page, "Hoje");
  await expect(today).toContainText("Você adicionou um feriado11:05");
  await expect(today).toContainText("Recesso, 22 de dezembro");
  await expect(today).toContainText(
    "Ana, Bia e Caio, 22 de dezembro: de trabalho para folga",
  );

  const yesterday = day(page, "quarta-feira, 16 de dezembro");
  await expect(yesterday).toContainText("chefe mudou a conta de Ana22:30");
  await expect(yesterday).toContainText("Nome: de Aninha para Ana");
  await expect(yesterday).toContainText("Você tirou Davi da escala");
  await expect(yesterday).toContainText(
    "Davi, 17 a 31 de dezembro: saiu da escala",
  );
  await expect(yesterday).toContainText(
    "Você publicou a escala de dezembro de 2026",
  );

  await expect(day(page, "terça-feira, 30 de dezembro de 2025")).toContainText(
    "Servidor criou a conta de admin",
  );
});

test("uma mudança longa começa resumida", async ({ page }) => {
  await page.goto("/history");
  const lines = day(page, "Hoje").getByText(/^Plantão, /);
  await expect(lines).toHaveCount(4);
  await expect(lines.first()).toHaveText(
    "Plantão, 21 a 27 de dezembro: de ninguém para Bia",
  );
  await expect(lines.nth(1)).toHaveText(
    "Plantão, 28 de dezembro de 2026 a 3 de janeiro de 2027: de Bia para Ana",
  );

  await button(page, "Mostrar mais 2").click();
  await expect(lines).toHaveCount(6);
  await expect(button(page, "Mostrar menos")).toBeFocused();
  await button(page, "Mostrar menos").click();
  await expect(lines).toHaveCount(4);
});

test("filtra por conta", async ({ page }) => {
  await page.goto("/history");
  const filter = page.getByRole("combobox", { name: "Alterações de" });
  await filter.focus();
  await filter.selectOption("chefe");
  await expect(day(page, "Hoje")).toHaveCount(0);
  await expect(page.getByText("mudou a conta de Ana")).toBeVisible();
  await expect(filter).toBeFocused();
  await filter.selectOption("Todas as contas");
  await expect(day(page, "Hoje")).toBeVisible();
});

test("o filtro continua na tela quando a lista dele não carrega", async ({
  page,
  api,
}) => {
  await page.goto("/history");
  await expect(day(page, "Hoje")).toBeVisible();
  const filter = page.getByRole("combobox", { name: "Alterações de" });
  api.available = false;
  await filter.selectOption("chefe");
  await expect(button(page, "Tentar de novo")).toBeVisible();
  await expect(filter).toBeVisible();
  await expect(day(page, "Hoje")).toHaveCount(0);

  api.available = true;
  await button(page, "Tentar de novo").click();
  await expect(page.getByText("mudou a conta de Ana")).toBeVisible();
  await expect(day(page, "Hoje")).toHaveCount(0);
});

test("carrega as mais antigas sem repetir nem perder o foco", async ({
  page,
  api,
}) => {
  api.account = { ...ana };
  const reset = (id: number) =>
    entry(id, "2026-12-15T12:00:00Z", "PASSWORD_RESET", {
      target: `conta ${id}`,
    });
  api.changes = Array.from({ length: 25 }, (_, index) => reset(25 - index));
  await page.goto("/history");
  const entries = page.getByText(/criou outra senha provisória/);
  await expect(entries).toHaveCount(20);
  // Com um autor só, não há o que filtrar.
  await expect(page.getByRole("combobox")).toHaveCount(0);

  api.available = false;
  await button(page, "Mostrar mais antigas").click();
  await expect(
    page.getByText("Não foi possível falar com o servidor."),
  ).toBeVisible();
  await expect(entries).toHaveCount(20);

  api.available = true;
  api.changes.unshift(reset(26));
  await button(page, "Mostrar mais antigas").focus();
  await page.keyboard.press("Enter");
  await expect(entries).toHaveCount(25);
  await expect(page.getByText("Fim do histórico.")).toBeFocused();
});

test("a conta mostra as últimas e leva ao histórico", async ({ page, api }) => {
  api.account = { ...ana };
  await page.goto("/account");
  const recent = page.locator("section", {
    has: page.getByRole("heading", { name: "Últimas alterações" }),
  });
  await expect(recent).toContainText("admin adicionou um feriado17 dez, 11:05");
  await expect(recent.getByText("mudou a conta de Ana")).toBeVisible();
  await expect(recent.getByText("tirou Davi da escala")).toHaveCount(0);

  await recent.getByRole("link", { name: "Ver histórico" }).click();
  await expect(page).toHaveURL("/history");
  await expect(
    page.getByRole("heading", { level: 1, name: "Histórico" }),
  ).toBeVisible();
});

test("cada visita busca o que mudou", async ({ page, api }) => {
  await page.goto("/history");
  await expect(day(page, "Hoje")).toBeVisible();
  await page.getByRole("link", { name: "Gerência" }).click();
  await expect(page).toHaveURL("/admin");
  api.changes.unshift(
    entry(7, "2026-12-17T14:30:00Z", "PASSWORD_RESET", { target: "Caio" }),
  );
  await page.goBack();
  await expect(
    page.getByText("Você criou outra senha provisória para Caio"),
  ).toBeVisible();
});

test("mostra a troca aprovada, com os dois dias de cada pessoa", async ({
  page,
  api,
}) => {
  api.changes = [
    entry(7, "2026-12-17T15:00:00Z", "SWAP_APPROVED", {
      items: [
        ["Ana", "2026-12-19", "WORK", "OFF"],
        ["Ana", "2026-12-20", "OFF", "WORK"],
        ["Bia", "2026-12-19", "OFF", "WORK"],
        ["Bia", "2026-12-20", "WORK", "OFF"],
      ].map(([person, date, oldValue, newValue]) =>
        item("STATUS", { ...onDay(date), person, oldValue, newValue }),
      ),
    }),
  ];
  await page.goto("/history");
  const today = day(page, "Hoje");
  await expect(today).toContainText("Você aprovou a troca de Ana e Bia");
  await expect(today).toContainText(
    "Ana, 19 de dezembro: de trabalho para folga",
  );
  await expect(today).toContainText(
    "Bia, 20 de dezembro: de trabalho para folga",
  );
});

test("avisa quando não há nada ou a API não responde", async ({
  page,
  api,
}) => {
  api.changes = [];
  await page.goto("/history");
  await expect(
    page.getByText("Nenhuma alteração foi registrada ainda."),
  ).toBeVisible();

  api.available = false;
  await page.goto("/history");
  await expect(
    page.getByText("Não foi possível falar com o servidor."),
  ).toBeVisible();
  api.available = true;
  await button(page, "Tentar de novo").click();
  await expect(
    page.getByText("Nenhuma alteração foi registrada ainda."),
  ).toBeVisible();
});

for (const colorScheme of ["light", "dark"] as const) {
  test(`cabe na tela e é acessível no tema ${colorScheme}`, async ({
    page,
  }) => {
    await page.emulateMedia({ colorScheme, reducedMotion: "reduce" });
    for (const path of ["/history", "/account"]) {
      await page.goto(path);
      await expect(page.getByText("Você adicionou um feriado")).toBeVisible();
      const { violations } = await new AxeBuilder({ page }).analyze();
      expect(violations).toEqual([]);
      expect(
        await page.evaluate(
          () =>
            document.documentElement.scrollWidth <=
            document.documentElement.clientWidth,
        ),
      ).toBe(true);
    }
  });
}
