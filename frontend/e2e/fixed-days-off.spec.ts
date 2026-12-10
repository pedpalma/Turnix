import AxeBuilder from "@axe-core/playwright";
import { expect, test as base, type Page } from "@playwright/test";

import { admin, ana, FakeApi } from "./fake-api";

const test = base.extend<{ api: FakeApi }>({
  api: [
    async ({ page }, use) => {
      const api = new FakeApi();
      api.account = { ...admin };
      api.managed.push(
        { ...ana, id: 3, username: "bia.lima", name: "Bia", active: true },
        { ...ana, id: 4, username: "caio.reis", name: "Caio", active: true },
      );
      api.months = [
        { month: "2026-12", status: "PUBLISHED" },
        { month: "2027-01", status: "DRAFT" },
      ];
      api.creatable = [];
      await api.install(page);
      // Quinta-feira.
      await page.clock.setFixedTime("2026-12-17T15:00:00Z");
      await use(api);
    },
    { auto: true },
  ],
});

const button = (page: Page, name: string) =>
  page.getByRole("button", { name, exact: true });
const dialog = (page: Page, name: string) =>
  page.getByRole("dialog", { name, exact: true });
const panel = (page: Page) => page.getByRole("region", { name: "Folga fixa" });
const day = (page: Page, name: string) =>
  page.getByRole("button", { name: new RegExp(`, ${name}\\.`) });

/** Bia folga às terças, com a folga fixa ligada. */
function withBiaOnTuesdays(api: FakeApi) {
  api.fixedDaysOff = true;
  api.managed.find(({ id }) => id === 3)!.fixedDayOff = "TUESDAY";
}

test("o admin escolhe o dia de cada pessoa e liga a folga fixa", async ({
  page,
  api,
}) => {
  // Sem animações, o axe não vê a janela no meio da entrada, ainda transparente.
  await page.emulateMedia({ reducedMotion: "reduce" });
  await page.goto("/admin");
  await expect(panel(page)).toContainText("Desligada");
  await expect(panel(page)).toContainText("AnaSem folga fixa");

  await button(page, "Editar Ana").click();
  const choice = dialog(page, "Editar Ana").getByRole("combobox", {
    name: "Folga fixa",
  });
  await expect(choice).toHaveValue("");
  await choice.selectOption("Terça-feira");
  await button(page, "Salvar").click();
  await expect(page.getByText("Conta salva.")).toBeVisible();
  expect(api.writes.at(-1)).toEqual({
    path: "/accounts/2",
    body: { username: "ana.souza", name: "Ana", fixedDayOff: "TUESDAY" },
  });
  await expect(panel(page)).toContainText("AnaTerça-feira");

  await button(page, "Ligar folga fixa").click();
  await expect(dialog(page, "Ligar a folga fixa?")).toContainText(
    "Os meses publicados não mudam",
  );
  expect(
    (await new AxeBuilder({ page }).analyze()).violations.map(({ id }) => id),
  ).toEqual([]);
  await button(page, "Ligar").click();
  await expect(page.getByText("Folga fixa ligada.")).toBeVisible();
  await expect(dialog(page, "Ligar a folga fixa?")).toHaveCount(0);
  await expect(panel(page)).toContainText("Ligada");
  expect(api.writes.at(-1)).toEqual({
    path: "/schedule-rules",
    body: { fixedDaysOff: true },
  });

  await button(page, "Desligar folga fixa").click();
  await button(page, "Desligar").click();
  await expect(page.getByText("Folga fixa desligada.")).toBeVisible();
  await expect(panel(page)).toContainText("Desligada");
});

test("uma conta nova já pode ter folga fixa", async ({ page, api }) => {
  await page.goto("/admin");
  await button(page, "Adicionar conta").click();
  await page.getByRole("textbox", { name: "Nome", exact: true }).fill("Davi");
  await page.getByRole("textbox", { name: "Sobrenome" }).fill("Costa");
  await page
    .getByRole("combobox", { name: "Folga fixa" })
    .selectOption("Quinta-feira");
  await button(page, "Criar conta").click();
  await expect(dialog(page, "Acesso de Davi")).toBeVisible();
  expect(api.writes.at(-1)?.body).toMatchObject({
    role: "EMPLOYEE",
    name: "Davi",
    fixedDayOff: "THURSDAY",
  });

  await button(page, "Concluir").click();
  await button(page, "Adicionar conta").click();
  await page.getByRole("radio", { name: "Administrador" }).check();
  await expect(page.getByRole("combobox", { name: "Folga fixa" })).toHaveCount(
    0,
  );
});

test("o dia mostra a folga fixa, mas não no feriado", async ({ page, api }) => {
  withBiaOnTuesdays(api);
  await page.goto("/schedule?month=2026-12");
  await day(page, "22 de dezembro").click();
  await expect(
    page.getByRole("region", { name: "Dia escolhido" }),
  ).toContainText("ForaBia (folga fixa)");

  api.fixedDaysOff = false;
  api.assignments = { "2026-12-23": { 3: "OFF" } };
  await page.reload();
  await day(page, "23 de dezembro").click();
  await expect(
    page.getByRole("region", { name: "Dia escolhido" }),
  ).toContainText("ForaBia");
  await expect(
    page.getByRole("region", { name: "Dia escolhido" }),
  ).not.toContainText("folga fixa");
});

test("avisa quando alguém fica sem folga no meio da semana", async ({
  page,
  api,
}) => {
  withBiaOnTuesdays(api);
  api.assignments = { "2027-01-05": { 3: "WORK" } };
  await page.goto("/admin");
  await button(page, "Publicar janeiro de 2027").click();
  await expect(dialog(page, "Publicar janeiro de 2027?")).toContainText(
    "Bia fica sem folga no meio da semana de 4 a 8 de janeiro.",
  );
  await expect(dialog(page, "Publicar janeiro de 2027?")).not.toContainText(
    "11 a 15 de janeiro",
  );
  await button(page, "Cancelar").click();

  await page.goto("/schedule?month=2026-12");
  await day(page, "22 de dezembro").click();
  await button(page, "Editar 22 de dezembro").click();
  const edit = page.getByRole("dialog");
  await expect(edit).not.toContainText("sem folga");
  await edit
    .getByRole("combobox", { name: "Bia", exact: true })
    .selectOption("Trabalha");
  await expect(edit).toContainText(
    "Bia fica sem folga no meio da semana de 21 a 25 de dezembro.",
  );
});

test("o Início do admin mostra a semana sem folga fixa", async ({
  page,
  api,
}) => {
  api.dashboard = {
    ...api.dashboard,
    people: [
      { employeeId: 2, name: "Ana", fixedDayOff: null },
      { employeeId: 3, name: "Bia", fixedDayOff: "TUESDAY" },
    ],
    warnings: [
      {
        kind: "NO_WEEKDAY_OFF",
        firstDate: "2026-12-21",
        lastDate: "2026-12-25",
        employeeId: 3,
        status: null,
      },
    ],
  };
  await page.goto("/");
  const attention = page.getByRole("region", { name: "Precisa de atenção" });
  await expect(attention).toContainText("Bia sem folga no meio da semana");
  await expect(attention).toContainText("21 a 25 de dezembro");
});

test("o histórico conta o que mudou na folga fixa", async ({ page, api }) => {
  const change = (
    id: number,
    action: string,
    items: { field: string; oldValue: string | null; newValue: string }[],
    target: string | null = null,
  ) => ({
    id,
    createdAt: "2026-12-17T14:00:00Z",
    author: { id: 1, name: "admin" },
    action,
    target,
    items: items.map((item) => ({
      person: null,
      firstDate: null,
      lastDate: null,
      ...item,
    })),
  });
  api.changes = [
    change(2, "FIXED_DAYS_OFF_CHANGED", [
      { field: "FIXED_DAYS_OFF", oldValue: "false", newValue: "true" },
    ]),
    change(
      1,
      "ACCOUNT_UPDATED",
      [{ field: "FIXED_DAY_OFF", oldValue: "TUESDAY", newValue: "THURSDAY" }],
      "Bia",
    ),
  ];
  await page.goto("/history");
  await expect(
    page.getByRole("paragraph").filter({ hasText: "Você ligou a folga fixa" }),
  ).toBeVisible();
  await expect(
    page.getByText("Folga fixa: de terça-feira para quinta-feira"),
  ).toBeVisible();
});
