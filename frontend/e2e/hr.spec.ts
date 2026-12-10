import AxeBuilder from "@axe-core/playwright";
import { expect, test as base, type Page } from "@playwright/test";

import { admin, ana, FakeApi, hr } from "./fake-api";

const test = base.extend<{ api: FakeApi }>({
  api: [
    async ({ page }, use) => {
      const api = new FakeApi();
      api.account = { ...hr };
      api.managed.push(
        { ...hr, active: true, fixedDayOff: null },
        { ...ana, id: 3, username: "bia.lima", name: "Bia", active: true },
      );
      api.onCall = [2, 3];
      api.months = [
        { month: "2026-12", status: "PUBLISHED" },
        { month: "2027-01", status: "DRAFT" },
      ];
      await api.install(page);
      await page.clock.setFixedTime("2026-12-17T15:00:00Z");
      await use(api);
    },
    { auto: true },
  ],
});

const button = (page: Page, name: string) =>
  page.getByRole("button", { name, exact: true });
const row = (page: Page, text: string) =>
  page.getByRole("listitem").filter({ hasText: text });

test("o RH vê a Gerência sem poder mudar nada", async ({ page, api }) => {
  await page.goto("/");
  await page.getByRole("link", { name: "Gerência" }).click();
  await expect(page.getByRole("heading", { level: 1 })).toHaveText("Gerência");
  await expect(row(page, "rh.lopes")).toContainText("RH");
  await expect(row(page, "admin")).toContainText("Administrador");
  await expect(row(page, "bia.lima")).toBeVisible();
  await expect(page.getByText("Janeiro de 2027Rascunho")).toBeVisible();
  await expect(page.getByText("Próximo:").first()).toBeVisible();
  await expect(page.getByText("Sem folga fixa").first()).toBeVisible();
  await expect(page.getByText("Natal")).toBeVisible();

  for (const name of [
    "Adicionar conta",
    "Editar Ana",
    "Nova senha para Ana",
    "Publicar janeiro de 2027",
    "Subir Bia",
    "Incluir",
    "Ligar folga fixa",
    "Adicionar feriado",
  ]) {
    await expect(button(page, name)).toHaveCount(0);
  }
  await expect(page.getByRole("heading", { name: "Backup" })).toHaveCount(0);
  expect(api.writes).toEqual([]);
});

test("o RH vê os rascunhos na Escala, sem editar nem pedir troca", async ({
  page,
}) => {
  await page.goto("/schedule?month=2027-01");
  await expect(page.getByRole("heading", { level: 1 })).toHaveAccessibleName(
    "janeiro de 2027",
  );
  await expect(page.getByText("A equipe só vê")).toBeVisible();
  await expect(button(page, "Publicar")).toHaveCount(0);
  // Como o admin, escolhe entre a equipe toda e cada pessoa.
  await expect(page.getByRole("combobox", { name: "Mostrar" })).toContainText(
    "Equipe toda",
  );
  await expect(button(page, "Lançar férias")).toHaveCount(0);
  await expect(page.getByRole("button", { name: /^Editar / })).toHaveCount(0);
  await expect(page.getByRole("button", { name: /^Pedir troca/ })).toHaveCount(
    0,
  );
});

test("o RH acompanha as trocas, mas só o admin aprova", async ({
  page,
  api,
}) => {
  const person = (employeeId: number, name: string) => ({ employeeId, name });
  api.swaps = [
    {
      id: 1,
      status: "PENDING_ADMIN",
      requester: person(2, "Ana"),
      colleague: person(3, "Bia"),
      requesterDate: "2026-12-19",
      colleagueDate: "2026-12-20",
      createdAt: "2026-12-16T12:00:00Z",
      answeredAt: "2026-12-16T13:00:00Z",
      decidedAt: null,
      actions: [],
    },
  ];
  await page.goto("/swaps");
  await expect(page.getByText("Falta o admin aprovar")).toBeVisible();
  await expect(page.getByText("Admin precisa aprovar")).toBeVisible();
  await expect(button(page, "Aprovar")).toHaveCount(0);
  await expect(button(page, "Pedir troca")).toHaveCount(0);
});

test("o admin cria uma conta do RH, que não aparece na escala", async ({
  page,
  api,
}) => {
  api.account = { ...admin };
  await page.goto("/admin");
  await button(page, "Adicionar conta").click();
  const dialog = page.getByRole("dialog", { name: "Adicionar conta" });
  await dialog.getByRole("radio", { name: "RH" }).click();
  await expect(dialog.getByText("sem mudar nada")).toBeVisible();
  await expect(dialog.getByRole("textbox", { name: "Nome" })).toHaveCount(0);
  await dialog
    .getByRole("textbox", { name: "Usuário", exact: true })
    .fill("rh.costa");
  await button(page, "Criar conta").click();
  await expect(page.getByRole("dialog", { name: /^Acesso/ })).toBeVisible();
  expect(api.writes).toEqual([
    {
      path: "/accounts",
      body: {
        role: "HR",
        username: "rh.costa",
        provisionalPassword: "",
      },
    },
  ]);
});

for (const colorScheme of ["light", "dark"] as const) {
  test(`a Gerência do RH é acessível no tema ${colorScheme}`, async ({
    page,
  }) => {
    await page.emulateMedia({ colorScheme, reducedMotion: "reduce" });
    await page.goto("/admin");
    await expect(row(page, "bia.lima")).toBeVisible();
    await expect(page.getByText("Natal")).toBeVisible();
    const results = await new AxeBuilder({ page }).analyze();
    expect(results.violations).toEqual([]);
    const width = await page.evaluate(
      () => document.documentElement.scrollWidth,
    );
    expect(width).toBeLessThanOrEqual(page.viewportSize()!.width);
  });
}
