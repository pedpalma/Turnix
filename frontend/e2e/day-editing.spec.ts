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
      api.assignments = {
        "2026-12-19": { 2: "WORK" },
        "2026-12-20": { 3: "WORK" },
      };
      api.onCallWeeks = { "2026-12-14": 3, "2026-12-21": 2, "2026-12-28": 3 };
      api.notes = { "2026-12-18": "Janela de manutenção às 22h" };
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
const day = (page: Page, name: string) =>
  page.getByRole("button", { name: new RegExp(`, ${name}\\.`) });
const details = (page: Page) =>
  page.getByRole("region", { name: "Dia escolhido" });
const choice = (page: Page, name: string) =>
  page.getByRole("dialog").getByRole("combobox", { name, exact: true });
const note = (page: Page) => page.getByRole("textbox", { name: "Observação" });

async function openDay(page: Page, name: string) {
  await page.goto("/schedule");
  await day(page, name).click();
  await button(page, `Editar ${name}`).click();
}

test("um funcionário vê a observação e não edita", async ({ page, api }) => {
  api.account = { ...ana };
  await page.goto("/schedule");
  await expect(day(page, "18 de dezembro")).toHaveAccessibleName(
    /Observação: Janela de manutenção às 22h$/,
  );
  await day(page, "18 de dezembro").click();
  await expect(details(page)).toContainText(
    "ObservaçãoJanela de manutenção às 22h",
  );
  await expect(page.getByRole("button", { name: /^Editar/ })).toHaveCount(0);
  await expect(button(page, "Lançar férias")).toHaveCount(0);
});

test("o admin muda situações, plantão e observação", async ({ page, api }) => {
  await openDay(page, "22 de dezembro");
  await expect(
    page.getByRole("dialog", { name: "Terça-feira, 22 de dezembro" }),
  ).toBeVisible();
  await choice(page, "Bia").selectOption("Folga");
  await choice(page, "Plantão").selectOption("Caio");
  await note(page).fill("Caio cobre a noite");
  await button(page, "Salvar").click();

  await expect(page.getByText("Escala salva.")).toBeVisible();
  await expect(page.getByRole("dialog", { name: /Terça/ })).toHaveCount(0);
  await expect(button(page, "Editar 22 de dezembro")).toBeFocused();
  await expect(details(page)).toContainText("ForaBia");
  await expect(details(page)).toContainText("PlantãoCaio");
  await expect(details(page)).toContainText("ObservaçãoCaio cobre a noite");
  expect(api.writes).toEqual([
    {
      path: "/days/2026-12-22",
      body: {
        version: 0,
        assignments: [
          { employeeId: 2, status: "WORK" },
          { employeeId: 3, status: "OFF" },
          { employeeId: 4, status: "WORK" },
        ],
        onCallEmployeeId: 4,
        note: "Caio cobre a noite",
      },
    },
  ]);
});

test("os avisos acompanham a edição e não impedem de salvar", async ({
  page,
}) => {
  await openDay(page, "22 de dezembro");
  const warnings = page.getByRole("dialog").getByRole("status");
  await expect(warnings).toBeEmpty();
  await choice(page, "Ana").selectOption("Férias");
  await expect(warnings).toHaveText(
    "Ana está de plantão nas férias: 22 de dezembro.",
  );
  await choice(page, "Bia").selectOption("Folga");
  await choice(page, "Caio").selectOption("Ausência");
  await expect(warnings).toContainText("Ninguém trabalha em 22 de dezembro.");
  await choice(page, "Plantão").selectOption("Ninguém");
  await expect(warnings).not.toContainText("plantão");
  await button(page, "Salvar").click();
  await expect(page.getByText("Escala salva.")).toBeVisible();
});

test("um dia que mudou enquanto a janela estava aberta é mostrado de novo", async ({
  page,
  api,
}) => {
  await openDay(page, "22 de dezembro");
  await choice(page, "Bia").selectOption("Folga");
  await note(page).fill("Texto antigo");

  api.versions["2026-12-22"] = 5;
  api.assignments["2026-12-22"] = { 4: "VACATION" };
  api.notes["2026-12-22"] = "Outro admin";
  await button(page, "Salvar").click();
  await expect(
    page.getByText("Este dia mudou enquanto a tela estava aberta."),
  ).toBeVisible();
  await expect(choice(page, "Caio")).toHaveValue("VACATION");
  await expect(choice(page, "Bia")).toHaveValue("WORK");
  await expect(note(page)).toHaveValue("Outro admin");

  await choice(page, "Bia").selectOption("Folga");
  await button(page, "Salvar").click();
  await expect(page.getByText("Escala salva.")).toBeVisible();
  await expect(details(page)).toContainText("ForaBia e Caio (férias)");
});

test("sem conseguir recarregar o dia que mudou, mantém o que foi escolhido", async ({
  page,
  api,
}) => {
  await openDay(page, "22 de dezembro");
  await choice(page, "Bia").selectOption("Folga");
  api.versions["2026-12-22"] = 5;
  await page.route("**/api/v1/months**", (route) => route.abort());
  await button(page, "Salvar").click();
  await expect(
    page.getByText("Este dia mudou enquanto a tela estava aberta."),
  ).toBeVisible();
  await expect(button(page, "Salvar")).toBeVisible();
  await expect(choice(page, "Bia")).toHaveValue("OFF");
});

test("uma falha mantém o que foi escolhido", async ({ page, api }) => {
  await openDay(page, "22 de dezembro");
  await choice(page, "Bia").selectOption("Folga");
  await note(page).fill("Combinado");
  api.available = false;
  await button(page, "Salvar").click();
  await expect(
    page.getByRole("dialog").getByText("Não foi possível falar"),
  ).toBeVisible();
  await expect(choice(page, "Bia")).toHaveValue("OFF");
  await expect(note(page)).toHaveValue("Combinado");
  api.available = true;
  await button(page, "Salvar").click();
  await expect(page.getByText("Escala salva.")).toBeVisible();
});

test("lança férias que atravessam o mês, com os avisos do período", async ({
  page,
  api,
}) => {
  api.assignments["2026-12-30"] = { 3: "OFF", 4: "OFF" };
  await page.goto("/schedule");
  await day(page, "21 de dezembro").click();
  await button(page, "Lançar férias").click();
  const dialog = page.getByRole("dialog");
  await expect(choice(page, "Pessoa")).toHaveValue("2");
  await expect(dialog.getByLabel("De", { exact: true })).toHaveValue(
    "2026-12-21",
  );
  await dialog.getByLabel("Até", { exact: true }).fill("2027-01-05");
  // Os fins de semana já não tinham ninguém: não são efeito das férias.
  await expect(dialog.getByRole("status").getByRole("listitem")).toHaveText([
    "Ninguém trabalha em 30 de dezembro.",
    "Ana está de plantão nas férias: 21 a 27 de dezembro.",
  ]);
  await button(page, "Lançar").click();

  await expect(page.getByText("Férias lançadas.")).toBeVisible();
  await expect(button(page, "Lançar férias")).toBeFocused();
  await expect(day(page, "21 de dezembro")).toHaveAccessibleName(/Fora: Ana$/);
  expect(api.writes[0].body).toEqual({
    employeeId: 2,
    status: "VACATION",
    firstDate: "2026-12-21",
    lastDate: "2027-01-05",
  });
});

test("férias que passam do último mês criam os que faltam em rascunho", async ({
  page,
  api,
}) => {
  await page.goto("/schedule?month=2027-01");
  await day(page, "18 de janeiro").click();
  await button(page, "Lançar férias").click();
  const dialog = page.getByRole("dialog");
  const last = dialog.getByLabel("Até", { exact: true });
  await expect(last).toHaveAttribute("max", "2027-12-31");
  await expect(dialog.getByText("em rascunho")).toHaveCount(0);
  await last.fill("2027-03-02");
  await expect(
    dialog.getByText(
      "Fevereiro de 2027 e março de 2027 ainda não existem e serão criados em rascunho.",
    ),
  ).toBeVisible();
  await choice(page, "Situação").selectOption("Voltar ao padrão");
  await expect(last).toHaveAttribute("max", "2027-01-31");
  await expect(dialog.getByText("em rascunho")).toHaveCount(0);
  await choice(page, "Situação").selectOption("Férias");
  await last.fill("2027-02-18");
  await expect(
    dialog.getByText(
      "Fevereiro de 2027 ainda não existe e será criado em rascunho.",
    ),
  ).toBeVisible();
  await button(page, "Lançar").click();

  await expect(page.getByText("Férias lançadas.")).toBeVisible();
  expect(api.writes[0].body).toMatchObject({
    firstDate: "2027-01-18",
    lastDate: "2027-02-18",
  });
  await button(page, "Próximo mês").click();
  await expect(day(page, "18 de fevereiro")).toHaveAccessibleName(/Fora: Ana$/);
  await expect(day(page, "19 de fevereiro")).toHaveAccessibleName(
    /Todos trabalham$/,
  );
});

test("volta ao padrão a pessoa escolhida no filtro", async ({ page, api }) => {
  api.assignments["2026-12-21"] = { 4: "ABSENCE" };
  await page.goto("/schedule");
  await page.getByLabel("Mostrar").selectOption("Caio");
  await day(page, "21 de dezembro").click();
  await button(page, "Lançar férias").click();
  await expect(choice(page, "Pessoa")).toHaveValue("4");
  await choice(page, "Situação").selectOption("Voltar ao padrão");
  await button(page, "Voltar ao padrão").click();
  await expect(page.getByText("Dias de volta ao padrão.")).toBeVisible();
  await expect(day(page, "21 de dezembro")).toHaveAccessibleName(
    /Todos trabalham$/,
  );
});

test("aponta as datas que faltam ou estão trocadas", async ({ page }) => {
  await page.goto("/schedule");
  await button(page, "Lançar férias").click();
  const last = page.getByLabel("Até", { exact: true });
  await last.fill("2026-12-01");
  await button(page, "Lançar").click();
  await expect(last).toHaveAccessibleDescription(
    "A data final vem antes da inicial.",
  );
  await expect(last).toBeFocused();
  await last.fill("");
  await button(page, "Lançar").click();
  await expect(last).toHaveAccessibleDescription("Informe a data.");
});

test("a publicação avisa dos dias sem ninguém e do plantão", async ({
  page,
  api,
}) => {
  api.onCallWeeks["2027-01-04"] = 2;
  for (const date of ["2027-01-05", "2027-01-06"]) {
    api.assignments[date] = { 2: "ABSENCE" };
  }
  await page.goto("/schedule?month=2027-01");
  await button(page, "Publicar").click();
  await expect(
    page.getByRole("dialog").getByRole("status").getByRole("listitem"),
  ).toHaveText([
    "Ninguém trabalha em 1, 2, 3, 9, 10, 16, 17, 23, 24, 30 e 31 de janeiro.",
    "Ana está de plantão durante a ausência: 5 a 6 de janeiro.",
  ]);
  await page
    .getByRole("dialog")
    .getByRole("button", { name: "Publicar" })
    .click();
  await expect(page.getByText("publicada.")).toBeVisible();
});

test("a publicação diz quando não conseguiu conferir os avisos", async ({
  page,
}) => {
  await page.route("**/api/v1/months/2027-01", (route) => route.abort());
  await page.goto("/admin");
  await button(page, "Publicar janeiro de 2027").click();
  await expect(
    page.getByText("Não foi possível conferir se há avisos."),
  ).toBeVisible();
  await page
    .getByRole("dialog")
    .getByRole("button", { name: "Publicar" })
    .click();
  // A escala continua sem carregar, mas a publicação não depende dela.
  await expect(page.getByText("publicada.")).toBeVisible();
});

test("o histórico descreve as edições", async ({ page, api }) => {
  const item = {
    field: "STATUS",
    person: "Ana",
    firstDate: "2026-12-21",
    lastDate: "2026-12-23",
    oldValue: "WORK",
    newValue: "VACATION",
  };
  const entry = {
    createdAt: "2026-12-17T14:00:00Z",
    author: { id: 1, name: "admin" },
    target: null,
  };
  const noteItem = {
    ...item,
    field: "NOTE",
    person: null,
    firstDate: "2026-12-22",
    lastDate: "2026-12-22",
  };
  api.changes = [
    { ...entry, id: 5, action: "VACATION_ADDED", items: [item] },
    { ...entry, id: 4, action: "ABSENCE_ADDED", items: [item] },
    { ...entry, id: 3, action: "STANDARD_RESTORED", items: [item] },
    {
      ...entry,
      id: 2,
      action: "DAY_CHANGED",
      items: [{ ...noteItem, oldValue: null, newValue: "Combinado" }],
    },
    {
      ...entry,
      id: 1,
      action: "DAY_CHANGED",
      items: [{ ...noteItem, oldValue: "Combinado", newValue: null }],
    },
  ];
  await page.goto("/history");
  const today = page.getByRole("region", { name: "Hoje" });
  await expect(today).toContainText("Você lançou férias para Ana");
  await expect(today).toContainText(
    "Ana, 21 a 23 de dezembro: de trabalho para férias",
  );
  await expect(today).toContainText("Você lançou ausência para Ana");
  await expect(today).toContainText("Você voltou Ana ao padrão da escala");
  await expect(today).toContainText("Você mudou o dia 22 de dezembro");
  await expect(today).toContainText("Observação, 22 de dezembro: Combinado");
  await expect(today).toContainText(
    "Observação removida, 22 de dezembro: Combinado",
  );
});

for (const colorScheme of ["light", "dark"] as const) {
  test(`as janelas são acessíveis e cabem, no tema ${colorScheme}`, async ({
    page,
    api,
  }) => {
    api.managed[2].name = "Maximiliana-Bernardina das Conceições";
    api.notes["2026-12-22"] = "Manutenção-programada-do-enlace "
      .repeat(3)
      .slice(0, 80);
    await page.emulateMedia({ colorScheme, reducedMotion: "reduce" });
    await openDay(page, "22 de dezembro");
    await choice(page, "Ana").selectOption("Férias");
    await check(page);
    await button(page, "Cancelar").click();
    await expect(page.getByRole("dialog")).toHaveCount(0);
    await check(page);
    await button(page, "Lançar férias").click();
    await expect(page.getByRole("dialog").getByRole("listitem")).toHaveCount(1);
    await check(page);
  });
}

async function check(page: Page) {
  const { violations } = await new AxeBuilder({ page }).analyze();
  expect(violations).toEqual([]);
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth - window.innerWidth,
    ),
  ).toBeLessThanOrEqual(0);
}
