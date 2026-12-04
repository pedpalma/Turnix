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
        "2026-12-05": { 2: "WORK", 4: null },
        "2026-12-19": { 2: "WORK", 3: "WORK" },
        "2026-12-20": { 3: "WORK", 4: "VACATION" },
        "2026-12-25": { 4: "ABSENCE" },
      };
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
/** Com ou sem a marca de não salvo. */
const cell = (page: Page, person: string, date: string) =>
  page.getByRole("button", {
    name: new RegExp(`^${person} trabalha em ${date}(, não salvo)?$`),
  });
const grid = (page: Page) =>
  page.getByRole("region", { name: "Fins de semana e feriados de" });
const row = (page: Page, name: string) =>
  grid(page)
    .getByRole("row")
    .filter({ has: page.getByRole("rowheader", { name, exact: true }) });

async function openGrid(page: Page, month = "2026-12") {
  await page.goto(`/schedule?month=${month}`);
  await page.getByRole("radio", { name: "Fins de semana" }).check();
  await expect(grid(page)).toBeVisible();
}

test("um funcionário vê a grade sem editar", async ({ page, api }) => {
  api.account = { ...ana };
  await openGrid(page);
  await expect(grid(page).getByRole("columnheader")).toHaveCount(11);
  await expect(
    grid(page).getByRole("columnheader", {
      name: "sexta-feira, 25 de dezembro, Natal",
    }),
  ).toBeVisible();
  await expect(row(page, "Você").getByRole("cell")).toHaveText([
    ...["trabalha", "folga", "folga", "folga", "trabalha", "folga"],
    ...["folga", "folga", "folga", "2"],
  ]);
  // Caio só entrou na equipe depois do dia 5.
  await expect(row(page, "Caio").getByRole("cell")).toHaveText([
    ...["", "folga", "folga", "folga", "folga", "férias"],
    ...["ausência", "folga", "folga", "0"],
  ]);
  await expect(row(page, "Trabalham").getByRole("cell")).toHaveText([
    ...["1", "0", "0", "0", "2", "1", "0", "0", "0", ""],
  ]);
  await expect(grid(page).getByRole("button")).toHaveCount(0);

  await page.getByRole("radio", { name: "Só eu" }).check();
  await expect(grid(page)).toHaveCount(0);
  await expect(page.getByText("Você folga")).toBeVisible();
});

test("o admin muda vários dias, de mais de um mês, e salva tudo junto", async ({
  page,
  api,
}) => {
  await openGrid(page);
  await expect(cell(page, "Bia", "19 de dezembro")).toHaveAttribute(
    "aria-pressed",
    "true",
  );
  await cell(page, "Bia", "19 de dezembro").click();
  await cell(page, "Caio", "19 de dezembro").focus();
  await page.keyboard.press("Space");
  await expect(cell(page, "Caio", "19 de dezembro")).toBeFocused();
  await expect(
    button(page, "Bia trabalha em 19 de dezembro, não salvo"),
  ).toHaveAttribute("aria-pressed", "false");
  await cell(page, "Bia", "25 de dezembro").click();
  await expect(page.getByText("3 mudanças não salvas")).toBeVisible();
  await expect(row(page, "Bia").getByRole("cell").last()).toHaveText("2");
  await expect(row(page, "Trabalham").getByRole("cell").nth(6)).toHaveText("1");
  // Voltar ao que era não é uma mudança.
  await cell(page, "Bia", "25 de dezembro").click();
  await expect(page.getByText("2 mudanças não salvas")).toBeVisible();

  await button(page, "Próximo mês").click();
  await cell(page, "Ana", "2 de janeiro").click();
  await expect(
    page.getByText("3 mudanças não salvas em dezembro e janeiro"),
  ).toBeVisible();
  expect(api.writes).toEqual([]);
  await button(page, "Salvar").click();

  await expect(page.getByText("Escala salva.")).toBeVisible();
  await expect(button(page, "Salvar")).toHaveCount(0);
  await expect(page.getByRole("heading", { level: 1 })).toBeFocused();
  expect(api.writes).toEqual([
    {
      path: "/assignments",
      body: {
        days: [
          {
            date: "2026-12-19",
            version: 0,
            assignments: [
              { employeeId: 3, status: "OFF" },
              { employeeId: 4, status: "WORK" },
            ],
          },
          {
            date: "2027-01-02",
            version: 0,
            assignments: [{ employeeId: 2, status: "WORK" }],
          },
        ],
      },
    },
  ]);
  await expect(button(page, "Ana trabalha em 2 de janeiro")).toHaveAttribute(
    "aria-pressed",
    "true",
  );
  await button(page, "Mês anterior").click();
  await page.getByRole("radio", { name: "Mês", exact: true }).check();
  await expect(
    page.getByRole("button", { name: /, 19 de dezembro\./ }),
  ).toHaveAccessibleName(/Trabalham: Ana e Caio$/);
});

test("descarta as mudanças", async ({ page, api }) => {
  await openGrid(page);
  await cell(page, "Ana", "26 de dezembro").click();
  await expect(page.getByText("1 mudança não salva")).toBeVisible();
  await button(page, "Descartar").click();
  await expect(button(page, "Ana trabalha em 26 de dezembro")).toHaveAttribute(
    "aria-pressed",
    "false",
  );
  await expect(button(page, "Salvar")).toHaveCount(0);
  expect(api.writes).toEqual([]);
});

test("as mudanças continuam ao passar por outras páginas, e o navegador avisa ao sair", async ({
  page,
}) => {
  await openGrid(page);
  await cell(page, "Ana", "26 de dezembro").click();
  await page.getByRole("radio", { name: "Mês", exact: true }).check();
  await expect(page.getByText("1 mudança não salva")).toBeVisible();
  // O Next só mantém montadas as últimas páginas.
  await page.getByRole("link", { name: "Gerência" }).click();
  await expect(page.getByRole("heading", { name: "Contas" })).toBeVisible();
  await page.getByRole("link", { name: "Sua conta" }).click();
  await page.getByRole("link", { name: "Ver histórico" }).click();
  await expect(page).toHaveURL(/history/);
  await page.getByRole("link", { name: "Início" }).click();
  await expect(page).toHaveURL(/\/$/);
  await page.getByRole("link", { name: "Escala", exact: true }).click();
  await expect(page.getByText("1 mudança não salva")).toBeVisible();

  await page.getByRole("link", { name: "Gerência" }).click();
  await expect(page.getByRole("heading", { name: "Contas" })).toBeVisible();
  const asked = page.waitForEvent("dialog");
  const reloaded = page.reload();
  const dialog = await asked;
  expect(dialog.type()).toBe("beforeunload");
  await dialog.accept();
  await reloaded;
  await page.getByRole("link", { name: "Escala", exact: true }).click();
  await expect(page.getByRole("heading", { level: 1 })).toBeVisible();
  await expect(page.getByText("1 mudança não salva")).toHaveCount(0);
});

test("sair da página ao salvar não deixa mudanças para trás", async ({
  page,
  api,
}) => {
  await openGrid(page);
  await cell(page, "Ana", "26 de dezembro").click();
  let finish = () => {};
  api.writeDelay = new Promise((resolve) => (finish = resolve));
  await button(page, "Salvar").click();
  await page.getByRole("link", { name: "Gerência" }).click();
  await expect(page.getByRole("heading", { name: "Contas" })).toBeVisible();
  finish();
  await expect(page.getByText("Escala salva.")).toBeVisible();
  await page.getByRole("link", { name: "Escala", exact: true }).click();
  await expect(grid(page)).toBeVisible();

  await changeAnaOnDay26(page);
  await expect(page.getByText("mudou na escala")).toHaveCount(0);
});

test("se a resposta se perde depois de salvar, a mudança não fica pendente", async ({
  page,
  api,
}) => {
  await openGrid(page);
  await cell(page, "Ana", "26 de dezembro").click();
  await page.route(
    "**/api/v1/assignments",
    async (route) => {
      api.versions["2026-12-26"] = 1;
      api.assignments["2026-12-26"] = { 2: "WORK" };
      await route.abort();
    },
    { times: 1 },
  );
  await button(page, "Salvar").click();
  await expect(button(page, "Salvar")).toHaveCount(0);
  await expect(button(page, "Ana trabalha em 26 de dezembro")).toHaveAttribute(
    "aria-pressed",
    "true",
  );

  await changeAnaOnDay26(page);
  await expect(page.getByText("mudou na escala")).toHaveCount(0);
});

/** Pela visão do mês, põe Ana de folga. */
async function changeAnaOnDay26(page: Page) {
  await page.getByRole("radio", { name: "Mês", exact: true }).check();
  await page.getByRole("button", { name: /, 26 de dezembro\./ }).click();
  await button(page, "Editar 26 de dezembro").click();
  await page
    .getByRole("dialog")
    .getByRole("combobox", { name: "Ana" })
    .selectOption("Folga");
  await page
    .getByRole("dialog")
    .getByRole("button", { name: "Salvar" })
    .click();
  await expect(page.getByRole("dialog", { name: /26 de/ })).toHaveCount(0);
  await expect(
    page.getByRole("button", { name: /, 26 de dezembro\./ }),
  ).toHaveAccessibleName(/Trabalham: ninguém$/);
}

test("um dia que mudou perde só as próprias mudanças", async ({
  page,
  api,
}) => {
  await openGrid(page);
  await cell(page, "Ana", "26 de dezembro").click();
  await cell(page, "Ana", "27 de dezembro").click();
  api.versions["2026-12-26"] = 3;
  api.assignments["2026-12-26"] = { 4: "WORK" };
  await button(page, "Salvar").click();

  await expect(
    page.getByText("O dia 26 de dezembro mudou na escala"),
  ).toBeVisible();
  await expect(page.getByText("A escala mudou enquanto")).toHaveCount(0);
  await expect(page.getByText("1 mudança não salva")).toBeVisible();
  await expect(button(page, "Ana trabalha em 26 de dezembro")).toHaveAttribute(
    "aria-pressed",
    "false",
  );
  await expect(button(page, "Caio trabalha em 26 de dezembro")).toHaveAttribute(
    "aria-pressed",
    "true",
  );

  await cell(page, "Ana", "26 de dezembro").click();
  await expect(page.getByText("mudou na escala")).toHaveCount(0);
  await button(page, "Salvar").click();
  await expect(page.getByText("Escala salva.")).toBeVisible();
  expect(api.assignments["2026-12-26"]).toEqual({ 2: "WORK", 4: "WORK" });
  expect(api.assignments["2026-12-27"]).toEqual({ 2: "WORK" });
});

test("uma falha mantém as mudanças", async ({ page, api }) => {
  await openGrid(page);
  await cell(page, "Ana", "26 de dezembro").click();
  api.available = false;
  await button(page, "Salvar").click();
  await expect(page.getByText("Não foi possível falar")).toBeVisible();
  await expect(page.getByText("1 mudança não salva")).toBeVisible();
  api.available = true;
  await button(page, "Salvar").click();
  await expect(page.getByText("Escala salva.")).toBeVisible();
  await expect(page.getByText("Não foi possível falar")).toHaveCount(0);
});

test("a publicação espera as mudanças do mês", async ({ page }) => {
  await openGrid(page, "2027-01");
  await expect(button(page, "Publicar")).toBeVisible();
  await cell(page, "Ana", "2 de janeiro").click();
  await expect(
    page.getByText("Salve ou descarte as mudanças antes de publicar."),
  ).toBeVisible();
  await expect(button(page, "Publicar")).toHaveCount(0);
  await button(page, "Descartar").click();
  await expect(button(page, "Publicar")).toBeVisible();
});

test("o histórico descreve a mudança em lote", async ({ page, api }) => {
  api.changes = [
    {
      id: 1,
      createdAt: "2026-12-17T14:00:00Z",
      author: { id: 1, name: "admin" },
      action: "SPECIAL_DAYS_CHANGED",
      target: null,
      items: [
        {
          field: "STATUS",
          person: "Ana",
          firstDate: "2026-12-19",
          lastDate: "2026-12-19",
          oldValue: "OFF",
          newValue: "WORK",
        },
      ],
    },
  ];
  await page.goto("/history");
  const today = page.getByRole("region", { name: "Hoje" });
  await expect(today).toContainText("Você mudou fins de semana e feriados");
  await expect(today).toContainText(
    "Ana, 19 de dezembro: de folga para trabalho",
  );
});

test("em telas estreitas, a grade abre nos próximos dias", async ({
  page,
  isMobile,
}) => {
  test.skip(!isMobile, "Em telas largas, o mês inteiro cabe.");
  await openGrid(page);
  await expect(cell(page, "Ana", "19 de dezembro")).toBeInViewport();
  await expect(cell(page, "Ana", "5 de dezembro")).not.toBeInViewport();
  await expect(row(page, "Ana").getByRole("rowheader")).toBeInViewport();
});

for (const colorScheme of ["light", "dark"] as const) {
  test(`a grade é acessível e cabe, no tema ${colorScheme}`, async ({
    page,
    api,
  }) => {
    api.managed[2].name = "Maximiliana-Bernardina das Conceições";
    await page.emulateMedia({ colorScheme, reducedMotion: "reduce" });
    await openGrid(page);
    await cell(page, "Ana", "26 de dezembro").click();
    await cell(page, "Ana", "27 de dezembro").click();
    api.versions["2026-12-26"] = 3;
    await button(page, "Salvar").click();
    await expect(page.getByText("mudou na escala")).toBeVisible();
    for (const name of ["Descartar", "Salvar"]) {
      await button(page, name).hover();
      const { violations } = await new AxeBuilder({ page }).analyze();
      expect(violations).toEqual([]);
    }
    expect(
      await page.evaluate(
        () => document.documentElement.scrollWidth - window.innerWidth,
      ),
    ).toBeLessThanOrEqual(0);
  });
}
