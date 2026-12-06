import AxeBuilder from "@axe-core/playwright";
import { expect, test as base, type Page } from "@playwright/test";

import { admin, ana, FakeApi } from "./fake-api";

type Status = "WORK" | "OFF" | "VACATION" | "ABSENCE";

/** Dia com Ana, Bia e Caio, nessa ordem. */
function day(
  date: string,
  [anaStatus, biaStatus, caioStatus]: Status[],
  extra: { holiday?: string; note?: string; onCall?: number } = {},
) {
  return {
    date,
    holiday: extra.holiday ?? null,
    onCallEmployeeId: extra.onCall ?? 3,
    note: extra.note ?? null,
    version: 0,
    assignments: [
      { employeeId: 2, status: anaStatus },
      { employeeId: 3, status: biaStatus },
      { employeeId: 4, status: caioStatus },
    ],
  };
}

const week = [
  day("2026-12-17", ["WORK", "WORK", "WORK"], { note: "Janela às 22h" }),
  day("2026-12-18", ["WORK", "WORK", "VACATION"]),
  day("2026-12-19", ["WORK", "OFF", "OFF"]),
  day("2026-12-20", ["OFF", "WORK", "OFF"]),
  day("2026-12-21", ["WORK", "WORK", "WORK"], { onCall: 2 }),
  day("2026-12-22", ["OFF", "WORK", "WORK"], { onCall: 2 }),
  day("2026-12-23", ["WORK", "WORK", "WORK"], { onCall: 2 }),
];

const test = base.extend<{ api: FakeApi }>({
  api: [
    async ({ page }, use) => {
      const api = new FakeApi();
      api.account = { ...ana };
      api.managed.push(
        { ...ana, id: 3, username: "bia.lima", name: "Bia", active: true },
        { ...ana, id: 4, username: "caio.reis", name: "Caio", active: true },
      );
      api.months = [{ month: "2026-12", status: "PUBLISHED" }];
      api.dashboard = {
        today: "2026-12-17",
        people: [
          { employeeId: 2, name: "Ana" },
          { employeeId: 3, name: "Bia" },
          { employeeId: 4, name: "Caio" },
        ],
        days: week,
        onCall: { employeeId: 3, until: "2026-12-20" },
        nextSpecialDays: [week[2]],
        nextOff: { date: "2026-12-20", status: "OFF" },
        ownOnCallFrom: "2026-12-21",
        holidays: [
          {
            date: "2026-12-25",
            name: "Natal",
            day: day("2026-12-25", ["OFF", "WORK", "OFF"], {
              holiday: "Natal",
            }),
          },
          { date: "2027-01-01", name: "Ano Novo", day: null },
        ],
        warnings: [],
      };
      await api.install(page);
      await page.clock.setFixedTime("2026-12-17T15:00:00Z");
      await use(api);
    },
    { auto: true },
  ],
});

const region = (page: Page, name: string) =>
  page.getByRole("region", { name, exact: true });

test("um funcionário vê o resumo de hoje e os próximos dias", async ({
  page,
}) => {
  await page.goto("/");
  await expect(page.getByRole("heading", { name: "Olá, Ana" })).toBeVisible();
  await expect(
    page.getByText(
      "Quinta-feira, 17 de dezembro. Hoje todos trabalham. Bia está de plantão até domingo.",
    ),
  ).toBeVisible();

  const highlight = region(page, "Seu próximo fim de semana de trabalho");
  await expect(highlight).toContainText("19 de dezembro");
  await expect(highlight).toContainText("Em 2 dias, só você na escala");
  await expect(highlight.getByRole("listitem")).toHaveText([
    "Próxima folga: dom, 20 dez",
    "Seu plantão começa em 4 dias",
  ]);

  const days = region(page, "Próximos dias");
  await expect(
    days.getByRole("link", { name: /^quinta/ }),
  ).toHaveAccessibleName("quinta-feira, 17 de dezembro. Todos trabalham");
  await expect(days.getByRole("link", { name: /^sexta/ })).toHaveAccessibleName(
    "sexta-feira, 18 de dezembro. Fora: Caio: férias",
  );
  await expect(
    days.getByRole("link", { name: /^domingo/ }),
  ).toHaveAccessibleName("domingo, 20 de dezembro. Trabalham: Bia");
  await expect(days).toContainText("HojeJanela às 22h");

  const holidays = region(page, "Próximos feriados");
  await expect(holidays.getByRole("listitem")).toHaveText([
    /Natal.*Sexta-feira, em 8 dias.*Você folga/,
    /Ano Novo.*Sexta-feira, em 15 dias$/,
  ]);
  await expect(region(page, "Precisa de atenção")).toHaveCount(0);
});

test("quem está de férias hoje vê o tipo da folga", async ({ page, api }) => {
  api.dashboard.nextOff = { date: "2026-12-17", status: "VACATION" };
  await page.goto("/");
  await expect(page.getByText("Próxima folga: férias, hoje")).toBeVisible();
});

test("os links levam ao dia na tela Escala", async ({ page }) => {
  await page.goto("/");
  await page
    .getByRole("link", { name: "Ver 19 de dezembro na escala" })
    .click();
  await expect(page).toHaveURL(/\/schedule\?month=2026-12&day=2026-12-19$/);
  await expect(
    page.getByRole("region", { name: "Dia escolhido" }),
  ).toContainText("19 dezembro");
  await page.getByRole("link", { name: "Início" }).click();
  await region(page, "Próximos dias")
    .getByRole("link", { name: /^terça/ })
    .click();
  await expect(
    page.getByRole("region", { name: "Dia escolhido" }),
  ).toContainText("22 dezembro");
});

test("o admin vê o fim de semana inteiro e o que precisa de atenção", async ({
  page,
  api,
}) => {
  api.account = { ...admin };
  Object.assign(api.dashboard, {
    nextSpecialDays: [week[2], week[3]],
    nextOff: null,
    ownOnCallFrom: null,
    warnings: [
      {
        kind: "NOBODY_WORKING",
        firstDate: "2026-12-26",
        lastDate: "2026-12-27",
        employeeId: null,
        status: null,
      },
      {
        kind: "ON_CALL_AWAY",
        firstDate: "2026-12-28",
        lastDate: "2026-12-31",
        employeeId: 2,
        status: "VACATION",
      },
    ],
  });
  await page.goto("/");
  await expect(
    page.getByText("Hoje todos trabalham. Bia está de plantão até domingo."),
  ).toBeVisible();
  const highlight = region(page, "Próximo fim de semana");
  await expect(highlight).toContainText("Ana no sábado, Bia no domingo");
  await expect(highlight.getByRole("listitem")).toHaveText([
    "Plantão agora: Bia",
  ]);
  const attention = region(page, "Precisa de atenção");
  await expect(attention.getByRole("listitem")).toHaveText([
    /Ninguém trabalha.*26 a 27 de dezembro.*Ver dia/,
    /Ana de plantão nas férias.*28 a 31 de dezembro.*Ver dia/,
  ]);
  await expect(
    region(page, "Próximos feriados").getByText("1 na escala"),
  ).toBeVisible();
  await attention.getByRole("link", { name: "Ver 28 de dezembro" }).click();
  await expect(
    page.getByRole("region", { name: "Dia escolhido" }),
  ).toContainText("28 dezembro");
});

test("sem escala publicada, diz o que falta", async ({ page, api }) => {
  Object.assign(api.dashboard, {
    days: [],
    onCall: null,
    nextSpecialDays: [],
    nextOff: null,
    ownOnCallFrom: null,
  });
  await page.goto("/");
  await expect(
    page.getByText("A escala de hoje ainda não foi publicada."),
  ).toBeVisible();
  await expect(
    region(page, "Seu próximo fim de semana de trabalho"),
  ).toContainText("Nenhum na escala publicada até agora.");
  await expect(region(page, "Próximos dias")).toContainText(
    "ainda não está disponível",
  );
});

test("uma falha mostra como tentar de novo", async ({ page }) => {
  await page.route("**/api/v1/dashboard", (route) => route.abort());
  await page.goto("/");
  await expect(page.getByRole("heading", { name: "Olá, Ana" })).toBeVisible();
  await expect(page.getByText("Não foi possível falar")).toBeVisible();
  await page.unroute("**/api/v1/dashboard");
  await page.getByRole("button", { name: "Tentar de novo" }).click();
  await expect(region(page, "Próximos dias")).toBeVisible();
});

for (const colorScheme of ["light", "dark"] as const) {
  test(`o Início é acessível e cabe, no tema ${colorScheme}`, async ({
    page,
    api,
  }) => {
    api.account = { ...admin };
    (api.dashboard.people as { name: string }[])[2].name =
      "Maximiliana-Bernardina das Conceições";
    await page.emulateMedia({ colorScheme, reducedMotion: "reduce" });
    await page.goto("/");
    await expect(region(page, "Próximos dias")).toBeVisible();
    const { violations } = await new AxeBuilder({ page }).analyze();
    expect(violations).toEqual([]);
    expect(
      await page.evaluate(
        () => document.documentElement.scrollWidth - window.innerWidth,
      ),
    ).toBeLessThanOrEqual(0);
  });
}
