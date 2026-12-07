import AxeBuilder from "@axe-core/playwright";
import { expect, test as base, type Page } from "@playwright/test";

import { admin, ana, FakeApi } from "./fake-api";

const test = base.extend<{ api: FakeApi }>({
  api: [
    async ({ page }, use) => {
      const api = new FakeApi();
      api.account = { ...ana };
      api.managed.push(
        { ...ana, id: 3, username: "bia.lima", name: "Bia", active: true },
        { ...ana, id: 4, username: "caio.reis", name: "Caio", active: true },
      );
      api.months = [
        { month: "2026-11", status: "PUBLISHED" },
        { month: "2026-12", status: "PUBLISHED" },
        { month: "2027-01", status: "PUBLISHED" },
        { month: "2027-02", status: "DRAFT" },
        { month: "2027-03", status: "DRAFT" },
      ];
      api.assignments = {
        "2026-12-12": { 3: "WORK" },
        "2026-12-16": { 4: "OFF" },
        "2026-12-19": { 2: "WORK", 3: "WORK" },
        "2026-12-20": { 4: "WORK" },
        "2026-12-22": { 4: "VACATION" },
        "2026-12-23": { 4: "VACATION" },
        "2026-12-24": { 4: "VACATION" },
        "2026-12-29": { 2: "ABSENCE" },
        "2027-01-02": { 2: "WORK" },
      };
      api.onCallWeeks = { "2026-12-14": 3, "2026-12-21": 2, "2026-12-28": 3 };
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
/** O que aparece no calendário, sem a descrição para leitores de tela. */
const cell = (page: Page, name: string) =>
  day(page, name).locator("> [aria-hidden]");
const details = (page: Page) =>
  page.getByRole("region", { name: "Dia escolhido" });
const title = (page: Page) => page.getByRole("heading", { level: 1 });

test("abre o mês atual, com o dia de hoje escolhido", async ({ page }) => {
  await page.goto("/");
  await page.getByRole("link", { name: "Escala", exact: true }).click();
  await expect(title(page)).toHaveAccessibleName("dezembro de 2026");
  await expect(page).toHaveTitle(/Escala/);
  await expect(day(page, "17 de dezembro")).toHaveAttribute(
    "aria-current",
    "date",
  );
  await expect(day(page, "17 de dezembro")).toHaveAttribute(
    "aria-pressed",
    "true",
  );
  await expect(details(page)).toContainText("quinta-feira, hoje");
  await expect(details(page)).toContainText("Todos trabalham");
  await expect(details(page)).toContainText("Você, Bia e Caio");
  await expect(details(page)).toContainText("PlantãoBia");
});

test("mostra quem trabalha e quem está fora no dia escolhido", async ({
  page,
}) => {
  await page.goto("/schedule");
  await expect(day(page, "19 de dezembro")).toHaveAccessibleName(
    "sábado, 19 de dezembro. Você: trabalha. Trabalham: Você e Bia",
  );
  await day(page, "19 de dezembro").click();
  await expect(details(page)).toContainText("TrabalhamVocê e Bia");
  await expect(details(page)).toContainText("ForaCaio");

  await expect(day(page, "23 de dezembro")).toHaveAccessibleName(
    "quarta-feira, 23 de dezembro. Você: trabalha. Fora: Caio",
  );
  await day(page, "23 de dezembro").focus();
  await page.keyboard.press("Enter");
  await expect(day(page, "23 de dezembro")).toBeFocused();
  await expect(details(page)).toContainText("ForaCaio (férias)");
  await expect(details(page)).toContainText("PlantãoVocê");

  await expect(day(page, "25 de dezembro")).toHaveAccessibleName(
    "sexta-feira, 25 de dezembro. Natal. Você: folga. Trabalham: ninguém",
  );
  await day(page, "25 de dezembro").click();
  await expect(details(page)).toContainText("Natal");
  await expect(details(page)).toContainText("TrabalhamNinguém");
  await day(page, "20 de dezembro").click();
  await expect(details(page)).toContainText("TrabalhaCaio");
});

test("nos fins de semana de trabalho, deixa pedir troca", async ({
  page,
  api,
}) => {
  api.swapOptions = {
    dates: ["2026-12-19"],
    colleagues: {
      "2026-12-19": [{ employeeId: 4, name: "Caio", dates: ["2026-12-20"] }],
    },
  };
  await page.goto("/schedule");
  await expect(details(page)).toContainText("quinta-feira, hoje");
  await expect(details(page).getByRole("button")).toHaveCount(0);
  await day(page, "19 de dezembro").click();
  await details(page)
    .getByRole("button", { name: "Pedir troca de 19 de dezembro" })
    .click();
  const dialog = page.getByRole("dialog", { name: "Pedir troca" });
  await expect(
    dialog.getByRole("radio", { name: "Sáb, 19 dez" }),
  ).toBeChecked();
  await expect(dialog.getByRole("radio", { name: "Caio" })).toBeChecked();
  await dialog.getByRole("button", { name: "Pedir troca" }).click();
  await expect(page.getByText("Troca pedida.")).toBeVisible();
  expect(api.writes.map(({ body }) => body)).toEqual([
    {
      colleagueId: 4,
      requesterDate: "2026-12-19",
      colleagueDate: "2026-12-20",
    },
  ]);
});

test("mostra só a própria escala", async ({ page, isMobile }) => {
  test.skip(isMobile, "No celular, o calendário só mostra as iniciais.");
  await page.goto("/schedule");
  await expect(cell(page, "19 de dezembro")).toHaveText(/19VocêBia/);
  await expect(cell(page, "12 de dezembro")).toHaveText(/12Bia/);
  await expect(cell(page, "13 de dezembro")).toHaveText(/13Ninguém/);
  await expect(cell(page, "16 de dezembro")).toHaveText(/16Caio, folga/);
  await expect(cell(page, "22 de dezembro")).toHaveText(/22Caio, férias/);
  await expect(cell(page, "23 de dezembro")).toHaveText("23");

  await page.getByRole("radio", { name: "Só eu" }).check();
  await expect(cell(page, "19 de dezembro")).toHaveText(/19Você/);
  await expect(cell(page, "19 de dezembro")).not.toHaveText(/Bia/);
  await expect(cell(page, "12 de dezembro")).toHaveText(/12Folga/);
  await expect(cell(page, "22 de dezembro")).toHaveText("22");
  await expect(cell(page, "29 de dezembro")).toHaveText(/29Você, ausência/);
});

test("as setas de mês não mudam de lugar", async ({ page, api, isMobile }) => {
  // Só o admin vê os rascunhos, e fevereiro tem o nome mais longo.
  api.account = { ...admin };
  await page.goto("/schedule?month=2026-11");
  const next = page.getByRole("button", { name: "Próximo mês" });
  const positions = new Set<string>();
  for (const month of [
    "novembro",
    "dezembro",
    "janeiro",
    "fevereiro",
    "março",
  ]) {
    await expect(page.getByRole("heading", { level: 1 })).toHaveAccessibleName(
      new RegExp(`^${month}`),
    );
    const box = (await next.boundingBox())!;
    positions.add(`${Math.round(box.x)},${Math.round(box.y)}`);
    if (month !== "março") {
      await next.click();
    }
  }
  expect(
    [...positions],
    isMobile ? "no celular" : "na tela larga",
  ).toHaveLength(1);
});

test("férias e ausências ficam na mesma altura a semana toda", async ({
  page,
  api,
}) => {
  for (let date = 21; date <= 27; date++) {
    api.assignments[`2026-12-${date}`] = { 3: "VACATION" };
  }
  // Ana vem antes na ordem alfabética, e o Natal tem o nome do feriado.
  api.assignments["2026-12-23"][2] = "ABSENCE";
  api.assignments["2026-12-24"][2] = "ABSENCE";
  await page.goto("/schedule");
  const bars = page.locator("[data-away='3']");
  await expect(bars).toHaveCount(7);
  const tops = await bars.evaluateAll((elements) =>
    elements.map((element) => Math.round(element.getBoundingClientRect().top)),
  );
  expect(new Set(tops).size).toBe(1);
});

test("no celular, mostra quem folga em dia de semana", async ({
  page,
  isMobile,
}) => {
  test.skip(!isMobile, "Em telas largas, o nome aparece.");
  await page.goto("/schedule");
  await expect(
    cell(page, "16 de dezembro").getByText("C", { exact: true }),
  ).toBeVisible();
  await expect(page.getByText("Folga em dia de semana")).toBeVisible();
  await page.getByRole("radio", { name: "Só eu" }).check();
  await expect(page.getByText("Folga em dia de semana")).toHaveCount(0);
});

test("exporta a planilha do mês aberto", async ({ page }) => {
  await page.goto("/schedule?month=2027-01");
  const download = page.waitForEvent("download");
  await page.getByRole("link", { name: "Exportar planilha" }).click();
  // O arquivo vem da API, que os testes dela conferem.
  expect(new URL((await download).url()).pathname).toBe(
    "/api/v1/months/2027-01/spreadsheet",
  );
});

test("volta ao dia de hoje depois de sair da tela", async ({ page }) => {
  await page.goto("/schedule");
  await day(page, "9 de dezembro").click();
  await expect(details(page)).toContainText("9 de dezembro");
  await page.getByRole("link", { name: "Início" }).click();
  await expect(page).toHaveURL(/\/$/);
  await page.getByRole("link", { name: "Escala", exact: true }).click();
  await expect(details(page)).toContainText("17 de dezembro");
});

test("troca de mês pelo teclado sem perder o foco", async ({ page }) => {
  await page.goto("/schedule");
  await button(page, "Próximo mês").focus();
  await page.keyboard.press("Enter");
  await expect(title(page)).toHaveAccessibleName("janeiro de 2027");
  await expect(page).toHaveURL(/month=2027-01$/);
  await expect(button(page, "Próximo mês")).toBeFocused();
  // Funcionários não recebem os rascunhos.
  await expect(button(page, "Próximo mês")).toBeDisabled();
  await expect(details(page)).toContainText("Ano Novo");

  await button(page, "Mês anterior").click();
  await button(page, "Mês anterior").click();
  await expect(title(page)).toHaveAccessibleName("novembro de 2026");
  await expect(button(page, "Mês anterior")).toBeDisabled();
  await page.goBack();
  await expect(title(page)).toHaveAccessibleName("dezembro de 2026");
});

test("os outros meses levam a cada um", async ({ page }) => {
  await page.goto("/schedule");
  const others = page
    .locator("section")
    .filter({ has: page.getByRole("heading", { name: "Outros meses" }) })
    .getByRole("link");
  await expect(others).toHaveText([/novembro de 2026/, /janeiro de 2027/]);
  await others.last().focus();
  await page.keyboard.press("Enter");
  await expect(title(page)).toHaveAccessibleName("janeiro de 2027");
  await expect(title(page)).toBeFocused();
  await expect(others).toHaveText([/novembro de 2026/, /dezembro de 2026/]);
});

test("um mês que a conta não vê abre o atual", async ({ page }) => {
  for (const month of ["2027-02", "2030-01", "abc"]) {
    await page.goto(`/schedule?month=${month}`);
    await expect(title(page)).toHaveAccessibleName("dezembro de 2026");
  }
  await expect(page.getByText("Rascunho")).toHaveCount(0);
});

test("sem o mês atual, abre o mais próximo", async ({ page, api }) => {
  api.months = [{ month: "2027-01", status: "PUBLISHED" }];
  await page.goto("/schedule");
  await expect(title(page)).toHaveAccessibleName("janeiro de 2027");
  await expect(page.getByText("Outros meses")).toHaveCount(0);

  api.months = [{ month: "2026-11", status: "PUBLISHED" }];
  await page.reload();
  await expect(title(page)).toHaveAccessibleName("novembro de 2026");
});

test("sem nenhum mês, explica o que falta", async ({ page, api }) => {
  api.months = [{ month: "2026-12", status: "DRAFT" }];
  await page.goto("/schedule");
  await expect(page.getByText("Nenhum mês foi publicado ainda.")).toBeVisible();

  api.account = { ...admin };
  api.months = [];
  await page.reload();
  await page.getByRole("main").getByRole("link", { name: "Gerência" }).click();
  await expect(page).toHaveURL(/\/admin$/);
});

test("um mês que não carregou pode ser pedido de novo", async ({
  page,
  api,
}) => {
  await page.goto("/schedule");
  await expect(details(page)).toBeVisible();
  api.available = false;
  await page.reload();
  await expect(
    page.getByText("Não foi possível falar com o servidor."),
  ).toBeVisible();
  api.available = true;
  await button(page, "Tentar de novo").click();
  await expect(details(page)).toBeVisible();
});

test.describe("admin", () => {
  test.beforeEach(({ api }) => {
    api.account = { ...admin };
  });

  test("escolhe a pessoa mostrada", async ({ page }) => {
    await page.goto("/schedule");
    await expect(page.getByText("Parte da equipe")).toBeVisible();
    await expect(day(page, "19 de dezembro")).toHaveAccessibleName(
      "sábado, 19 de dezembro. Trabalham: Ana e Bia",
    );
    await page.getByLabel("Mostrar").selectOption("Caio");
    await expect(day(page, "22 de dezembro")).toHaveAccessibleName(
      "terça-feira, 22 de dezembro. Caio: férias. Fora: Caio",
    );
    await expect(page.getByText("Parte da equipe")).toHaveCount(0);

    await button(page, "Próximo mês").click();
    await expect(title(page)).toHaveAccessibleName("janeiro de 2027");
    await expect(page.getByLabel("Mostrar")).toHaveValue("4");
  });

  test("vê os rascunhos e publica o primeiro", async ({ page, api }) => {
    const publish = button(page, "Publicar").and(
      page.getByRole("main").getByRole("button"),
    );
    await page.goto("/schedule?month=2027-03");
    await expect(
      page.getByText("Publique fevereiro de 2027 antes."),
    ).toBeVisible();
    await expect(publish).toHaveCount(0);

    await button(page, "Mês anterior").click();
    await expect(
      page.getByText("A equipe só vê fevereiro de 2027 depois da publicação."),
    ).toBeVisible();
    await publish.click();
    const dialog = page.getByRole("dialog", {
      name: "Publicar fevereiro de 2027?",
    });
    await dialog.getByRole("button", { name: "Cancelar" }).click();
    await expect(publish).toBeFocused();

    await publish.click();
    await dialog.getByRole("button", { name: "Publicar" }).click();
    await expect(
      page.getByText("Escala de fevereiro de 2027 publicada."),
    ).toBeVisible();
    await expect(page.getByText("depois da publicação")).toHaveCount(0);
    await expect(title(page)).toBeFocused();
    expect(api.writes.map(({ path }) => path)).toEqual([
      "/months/2027-02/publish",
    ]);
  });

  test("voltar no navegador fecha a janela de publicação", async ({ page }) => {
    await page.goto("/schedule?month=2027-01");
    await button(page, "Próximo mês").click();
    await button(page, "Publicar").click();
    await expect(page.getByRole("dialog")).toBeVisible();
    await page.goBack();
    await expect(title(page)).toHaveAccessibleName("janeiro de 2027");
    await expect(page.getByRole("dialog")).toHaveCount(0);

    await page.getByRole("link", { name: "Início" }).click();
    await page.getByRole("link", { name: "Escala", exact: true }).click();
    await button(page, "Próximo mês").click();
    await button(page, "Próximo mês").click();
    await button(page, "Publicar").click();
    await expect(page.getByRole("dialog")).toBeVisible();
    await page.goBack();
    await page.goBack();
    await page.goBack();
    await expect(page).toHaveURL(/\/$/);
    await page.goForward();
    await expect(title(page)).toHaveAccessibleName("dezembro de 2026");
    await expect(page.getByRole("dialog")).toHaveCount(0);
  });

  test("vê a escala atualizada depois de mudar um feriado", async ({
    page,
  }) => {
    await page.goto("/schedule");
    await expect(day(page, "30 de dezembro")).toHaveAccessibleName(
      "quarta-feira, 30 de dezembro. Todos trabalham",
    );
    await page.getByRole("link", { name: "Gerência" }).click();
    await button(page, "Adicionar feriado").click();
    await page.getByLabel("Nome", { exact: true }).fill("Recesso");
    await page.getByLabel("Data", { exact: true }).fill("2026-12-30");
    await button(page, "Adicionar").click();
    await expect(page.getByText("Feriado adicionado.")).toBeVisible();
    await page.getByRole("link", { name: "Escala", exact: true }).click();
    await expect(day(page, "30 de dezembro")).toHaveAccessibleName(
      "quarta-feira, 30 de dezembro. Recesso. Trabalham: ninguém",
    );
  });
});

for (const colorScheme of ["light", "dark"] as const) {
  for (const account of [ana, admin]) {
    test(`a tela é acessível e cabe, no tema ${colorScheme}, para ${account.username}`, async ({
      page,
      api,
    }) => {
      api.account = { ...account };
      api.managed[2].name = "Maximiliana-Bernardina das Conceições";
      api.managed[3].name = "Maximiliano-Bernardino das Conceições e Silveira";
      for (let id = 5; id < 9; id++) {
        api.managed.push({ ...ana, id, name: `Pessoa ${id}`, active: true });
        api.assignments["2026-12-19"][id] = "WORK";
      }
      api.holidays.push({
        date: "2026-12-08",
        name: "Aniversário da cidade de nome comprido",
        source: "MANUAL",
        removable: false,
      });
      await page.emulateMedia({ colorScheme, reducedMotion: "reduce" });
      await page.goto("/schedule");
      await expect(day(page, "19 de dezembro")).toBeVisible();
      await expect(
        page.getByRole("link", { name: /janeiro de 2027/ }),
      ).toContainText("31");
      await check(page);

      await day(page, "19 de dezembro").click();
      await check(page);
      if (account === admin) {
        await page.goto("/schedule?month=2027-02");
        await expect(button(page, "Publicar")).toBeVisible();
        await check(page);
      }
    });
  }
}

async function check(page: Page) {
  const { violations } = await new AxeBuilder({ page }).analyze();
  expect(violations).toEqual([]);
  const overflow = await page.evaluate(
    () => document.documentElement.scrollWidth - window.innerWidth,
  );
  expect(overflow).toBeLessThanOrEqual(0);
}
