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
      await api.install(page);
      await page.clock.setFixedTime("2026-12-17T15:00:00Z");
      await use(api);
    },
    { auto: true },
  ],
});

const field = (page: Page, name: string) =>
  page.getByLabel(name, { exact: true });
const button = (page: Page, name: string) =>
  page.getByRole("button", { name, exact: true });
const panel = (page: Page, name: string) =>
  page
    .locator("section")
    .filter({ has: page.getByRole("heading", { level: 2, name }) });
const items = (page: Page, name: string) =>
  panel(page, name).getByRole("listitem");

test.describe("meses", () => {
  const title = "Meses";

  test("são criados em rascunho, a começar pelo atual ou pelo próximo", async ({
    page,
    api,
  }) => {
    await page.goto("/admin");
    await expect(
      panel(page, title).getByText("Nenhum mês foi criado ainda."),
    ).toBeVisible();
    await expect(button(page, "Criar dezembro de 2026")).toBeVisible();
    await button(page, "Criar janeiro de 2027").focus();
    await page.keyboard.press("Enter");
    await expect(
      page.getByText("Rascunho de janeiro de 2027 criado."),
    ).toBeVisible();
    await expect(items(page, title)).toHaveText([/janeiro de 2027.*Rascunho/]);
    await expect(button(page, "Criar dezembro de 2026")).toHaveCount(0);
    await expect(
      page.getByRole("heading", { level: 2, name: title }),
    ).toBeFocused();

    await button(page, "Criar fevereiro de 2027").click();
    await expect(items(page, title)).toHaveCount(2);
    expect(api.writes.map(({ body }) => body)).toEqual([
      { month: "2027-01" },
      { month: "2027-02" },
    ]);
  });

  test("são publicados em ordem, depois da confirmação", async ({
    page,
    api,
  }) => {
    api.months = [
      { month: "2026-11", status: "PUBLISHED" },
      { month: "2026-12", status: "PUBLISHED" },
      { month: "2027-01", status: "DRAFT" },
      { month: "2027-02", status: "DRAFT" },
    ];
    api.creatable = [];
    await page.goto("/admin");
    await expect(items(page, title)).toHaveText([
      /dezembro de 2026.*Publicado/,
      /janeiro de 2027.*Rascunho/,
      /fevereiro de 2027.*Rascunho/,
    ]);
    await expect(panel(page, title).getByText(/^Criar/)).toHaveCount(0);
    await expect(button(page, "Publicar fevereiro de 2027")).toHaveCount(0);

    await button(page, "Publicar janeiro de 2027").click();
    await button(page, "Cancelar").click();
    await expect(button(page, "Publicar janeiro de 2027")).toBeFocused();
    expect(api.writes).toEqual([]);

    await button(page, "Publicar janeiro de 2027").click();
    await button(page, "Publicar").click();
    await expect(
      page.getByText("Escala de janeiro de 2027 publicada."),
    ).toBeVisible();
    await expect(items(page, title)).toHaveText([
      /janeiro de 2027.*Publicado/,
      /fevereiro de 2027.*Rascunho/,
    ]);
    await expect(
      page.getByRole("heading", { level: 2, name: title }),
    ).toBeFocused();
    await expect(button(page, "Publicar fevereiro de 2027")).toBeVisible();
    expect(api.writes.map(({ path }) => path)).toEqual([
      "/months/2027-01/publish",
    ]);
  });

  test("levam à escala de cada um", async ({ page, api }) => {
    api.months = [{ month: "2027-01", status: "DRAFT" }];
    await page.goto("/admin");
    await page
      .getByRole("link", { name: "Ver janeiro de 2027", exact: true })
      .click();
    await expect(page).toHaveURL(/\/schedule\?month=2027-01$/);
    await expect(
      page.getByRole("heading", { level: 1, name: "janeiro de 2027" }),
    ).toBeVisible();
  });

  test("mostram os erros e a lista atual", async ({ page, api }) => {
    await page.goto("/admin");
    await expect(button(page, "Criar janeiro de 2027")).toBeVisible();
    // Outro admin criou dezembro e janeiro.
    api.months = [
      { month: "2026-12", status: "DRAFT" },
      { month: "2027-01", status: "DRAFT" },
    ];
    api.creatable = ["2027-02"];
    await button(page, "Criar janeiro de 2027").click();
    await expect(
      panel(page, title).getByText("Os meses são criados em ordem."),
    ).toBeInViewport();
    await expect(items(page, title)).toHaveCount(2);

    await button(page, "Publicar dezembro de 2026").click();
    api.available = false;
    await button(page, "Publicar").click();
    await expect(
      page
        .getByRole("dialog", { name: "Publicar dezembro de 2026?" })
        .getByText("Não foi possível falar com o servidor."),
    ).toBeVisible();
  });
});

test.describe("ordem do plantão", () => {
  const title = "Ordem do plantão";

  test("recebe as primeiras pessoas", async ({ page, api }) => {
    await page.goto("/admin");
    await expect(
      panel(page, title).getByText("Ninguém está no plantão ainda."),
    ).toBeVisible();
    await expect(
      panel(page, title).getByText("a partir de segunda, 21 de dezembro."),
    ).toBeVisible();

    await field(page, "Pessoa para incluir no plantão").selectOption("Bia");
    await button(page, "Incluir").click();
    await expect(items(page, title)).toHaveText([/Bia.*21 de dezembro/]);
    await expect(button(page, "Tirar Bia do plantão")).toBeDisabled();
    await button(page, "Incluir").click();
    await expect(items(page, title)).toHaveText([/Bia/, /Ana.*28 de dezembro/]);
    await button(page, "Incluir").click();
    await expect(items(page, title)).toHaveText([/Bia/, /Ana/, /Caio/]);
    await expect(button(page, "Incluir")).toHaveCount(0);
    await expect(
      page.getByRole("heading", { level: 2, name: title }),
    ).toBeFocused();
    expect(api.onCall).toEqual([3, 2, 4]);
  });

  test("muda pelo teclado sem perder o foco", async ({ page, api }) => {
    api.onCall = [2, 3, 4];
    await page.goto("/admin");
    await button(page, "Subir Caio").focus();
    await page.keyboard.press("Enter");
    await expect(items(page, title)).toHaveText([/Ana/, /Caio/, /Bia/]);
    await expect(button(page, "Subir Caio")).toBeFocused();
    await page.keyboard.press("Enter");
    await expect(items(page, title)).toHaveText([/Caio/, /Ana/, /Bia/]);
    await expect(button(page, "Subir Caio")).toBeDisabled();
    await expect(button(page, "Subir Caio")).toBeFocused();
    await page.keyboard.press("Enter");

    await button(page, "Descer Ana").click();
    await expect(items(page, title)).toHaveText([/Caio/, /Bia/, /Ana/]);
    await button(page, "Tirar Bia do plantão").click();
    await expect(items(page, title)).toHaveText([/Caio/, /Ana/]);
    await expect(
      page.getByRole("heading", { level: 2, name: title }),
    ).toBeFocused();
    await expect(field(page, "Pessoa para incluir no plantão")).toHaveValue(
      "3",
    );
    expect(api.writes.map(({ body }) => body)).toEqual([
      { seenEmployeeIds: [2, 3, 4], employeeIds: [2, 4, 3] },
      { seenEmployeeIds: [2, 4, 3], employeeIds: [4, 2, 3] },
      { seenEmployeeIds: [4, 2, 3], employeeIds: [4, 3, 2] },
      { seenEmployeeIds: [4, 3, 2], employeeIds: [4, 2] },
    ]);
  });

  test("mostra o erro e mantém a ordem", async ({ page, api }) => {
    api.onCall = [2, 3];
    await page.goto("/admin");
    await expect(items(page, title)).toHaveCount(2);
    api.available = false;
    await button(page, "Descer Ana").click();
    await expect(
      panel(page, title).getByText("Não foi possível falar com o servidor."),
    ).toBeVisible();
    await expect(items(page, title)).toHaveText([/Ana/, /Bia/]);
  });

  test("desatualizada não é salva e mostra a atual", async ({ page, api }) => {
    for (let id = 5; id < 15; id++) {
      api.managed.push({ ...ana, id, name: `Pessoa ${id}`, active: true });
    }
    api.onCall = api.managed.slice(1, -1).map(({ id }) => id);
    await page.goto("/admin");
    await expect(button(page, "Incluir")).toBeVisible();
    // Outro admin mudou a ordem e incluiu a última pessoa.
    api.onCall = [14, ...api.onCall];
    await button(page, "Incluir").focus();
    await page.keyboard.press("Enter");
    await expect(
      page.getByText("A ordem do plantão mudou enquanto a tela estava aberta."),
    ).toBeInViewport();
    await expect(items(page, title).first()).toContainText("Pessoa 14");
    await expect(button(page, "Incluir")).toHaveCount(0);
    await expect(
      page.getByRole("heading", { level: 2, name: title }),
    ).toBeFocused();
  });

  test("acompanha as contas desativadas e renomeadas", async ({
    page,
    api,
  }) => {
    api.onCall = [2, 3];
    await page.goto("/admin");
    await button(page, "Editar Bia").click();
    await field(page, "Nome na escala").fill("Beatriz");
    await button(page, "Salvar").click();
    await expect(items(page, title)).toHaveText([/Ana/, /Beatriz/]);

    await button(page, "Editar Ana").click();
    await button(page, "Desativar conta").click();
    await button(page, "Desativar").click();
    await expect(items(page, title)).toHaveText([/Beatriz/]);

    await button(page, "Editar Beatriz").click();
    await button(page, "Desativar conta").click();
    await button(page, "Desativar").click();
    await expect(
      page.getByText("Esta é a única pessoa no plantão. Inclua outra antes."),
    ).toBeVisible();
  });
});

test.describe("feriados", () => {
  const title = "Feriados";

  test("mostra os nacionais do ano escolhido", async ({ page }) => {
    await page.goto("/admin");
    await expect(items(page, title)).toHaveText([
      /Natal.*sexta-feira, nacional/,
    ]);
    await page.getByRole("radio", { name: "2027" }).check();
    await expect(items(page, title)).toHaveText([/Ano Novo/]);
    await expect(panel(page, title).getByText("Remover")).toHaveCount(0);
  });

  test("recebe um feriado, que pode ser removido", async ({ page, api }) => {
    await page.goto("/admin");
    await button(page, "Adicionar feriado").click();
    await expect(field(page, "Data")).toHaveAttribute("min", "2026-12-18");
    await expect(field(page, "Data")).toHaveAttribute("max", "2027-12-31");
    await button(page, "Adicionar").click();
    await expect(field(page, "Nome")).toBeFocused();
    await expect(field(page, "Data")).toHaveAccessibleDescription(
      /Informe a data\.$/,
    );

    await field(page, "Nome").fill("Carnaval");
    await field(page, "Data").fill("2027-02-09");
    await button(page, "Adicionar").click();
    await expect(page.getByText("Feriado adicionado.")).toBeVisible();
    await expect(page.getByRole("radio", { name: "2027" })).toBeChecked();
    await expect(items(page, title)).toHaveText([
      /Ano Novo/,
      /Carnaval.*terça-feira/,
    ]);
    await expect(button(page, "Adicionar feriado")).toBeFocused();

    await button(page, "Remover Carnaval").click();
    await expect(page.getByText("Feriado removido.")).toBeVisible();
    await expect(items(page, title)).toHaveText([/Ano Novo/]);
    await expect(
      page.getByRole("heading", { level: 2, name: title }),
    ).toBeFocused();
    expect(api.writes.at(-1)?.path).toBe("/holidays/2027-02-09");
  });

  test("que não pôde ser removido mostra o erro", async ({ page, api }) => {
    api.holidays.push({
      date: "2026-12-28",
      name: "Recesso",
      source: "MANUAL",
      removable: true,
    });
    await page.goto("/admin");
    await expect(button(page, "Remover Recesso")).toBeVisible();
    api.available = false;
    await button(page, "Remover Recesso").click();
    await expect(
      panel(page, title).getByText("Não foi possível falar com o servidor."),
    ).toBeInViewport();
    await expect(button(page, "Remover Recesso")).toBeVisible();
  });

  test("já removido por outro admin mostra o erro e não perde o foco", async ({
    page,
    api,
  }) => {
    api.holidays.push({
      date: "2026-12-28",
      name: "Recesso",
      source: "MANUAL",
      removable: true,
    });
    await page.goto("/admin");
    await expect(button(page, "Remover Recesso")).toBeVisible();
    api.holidays.pop();
    await button(page, "Remover Recesso").focus();
    await page.keyboard.press("Enter");
    await expect(page.getByText("Feriado não encontrado.")).toBeInViewport();
    await expect(button(page, "Remover Recesso")).toHaveCount(0);
    await expect(
      page.getByRole("heading", { level: 2, name: title }),
    ).toBeFocused();
  });

  test("acompanham a virada do ano com a tela aberta", async ({ page }) => {
    await page.clock.install({ time: "2026-12-31T15:00:00Z" });
    await page.goto("/admin");
    await expect(page.getByRole("radio", { name: "2026" })).toBeChecked();
    await page.clock.fastForward("13:00:00");
    await expect(page.getByRole("radio", { name: "2027" })).toBeChecked();
    await expect(items(page, title)).toHaveText([/Ano Novo/]);
  });
});

for (const colorScheme of ["light", "dark"] as const) {
  test(`os painéis são acessíveis e cabem na tela, no tema ${colorScheme}`, async ({
    page,
    api,
  }) => {
    api.onCall = [2, 3];
    api.months = [
      { month: "2026-12", status: "PUBLISHED" },
      { month: "2027-02", status: "DRAFT" },
    ];
    api.creatable = ["2027-03"];
    api.managed[2].name = "Maximiliana-Bernardina das Conceições";
    api.managed[3].name = "Maximiliano-Bernardino das Conceições e Silveira";
    api.holidays.push(
      {
        date: "2026-12-01",
        name: "Aniversário da cidade de nome comprido",
        source: "MANUAL",
        removable: false,
      },
      {
        date: "2026-12-28",
        name: "Recesso",
        source: "MANUAL",
        removable: true,
      },
    );
    await page.emulateMedia({ colorScheme, reducedMotion: "reduce" });
    await page.goto("/admin");
    await expect(button(page, "Remover Recesso")).toBeVisible();
    await expect(button(page, "Incluir")).toBeVisible();
    await check(page);

    await button(page, "Adicionar feriado").click();
    await expect(field(page, "Data")).toBeVisible();
    await check(page);
    await button(page, "Cancelar").click();

    await button(page, "Publicar fevereiro de 2027").click();
    await expect(button(page, "Publicar")).toBeVisible();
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
