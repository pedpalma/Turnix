import AxeBuilder from "@axe-core/playwright";
import { expect, test as base, type Page } from "@playwright/test";

import { admin, ana, FakeApi, type Swap } from "./fake-api";

const person = (employeeId: number, name: string) => ({ employeeId, name });
const anaPerson = person(2, "Ana");
const bia = person(3, "Bia");
const caio = person(4, "Caio");

const swap = (values: Partial<Swap> & Pick<Swap, "id">): Swap => ({
  status: "PENDING_COLLEAGUE",
  requester: anaPerson,
  colleague: bia,
  requesterDate: "2026-12-19",
  colleagueDate: "2026-12-20",
  createdAt: "2026-12-16T12:00:00Z",
  answeredAt: null,
  decidedAt: null,
  actions: [],
  ...values,
});

/** Bia pediu para Ana: espera a resposta dela. */
const fromBia = swap({
  id: 1,
  requester: bia,
  colleague: anaPerson,
  requesterDate: "2026-12-26",
  colleagueDate: "2026-12-27",
  actions: ["ACCEPT", "REJECT"],
});

/** Ana pediu para Caio, que já aceitou. */
const toCaio = swap({
  id: 2,
  colleague: caio,
  status: "PENDING_ADMIN",
  answeredAt: "2026-12-16T13:00:00Z",
  actions: ["CANCEL"],
});

const approved = swap({
  id: 3,
  status: "APPROVED",
  requesterDate: "2026-12-12",
  colleagueDate: "2026-12-13",
  answeredAt: "2026-12-10T13:00:00Z",
  decidedAt: "2026-12-11T13:00:00Z",
});

const test = base.extend<{ api: FakeApi }>({
  api: [
    async ({ page }, use) => {
      const api = new FakeApi();
      api.account = { ...ana };
      api.swaps = [fromBia, toCaio, approved].map((swap) => ({ ...swap }));
      api.swapOptions = {
        dates: ["2026-12-25", "2027-01-02"],
        colleagues: {
          "2026-12-25": [
            { ...bia, dates: ["2027-01-03"] },
            { ...caio, dates: ["2027-01-09", "2027-01-10"] },
          ],
          "2027-01-02": [],
        },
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
const card = (page: Page, name: string) =>
  page.getByRole("article", { name, exact: true });
const ownDays = (page: Page) =>
  page.getByRole("region", { name: "Seus próximos dias" });

test("o funcionário vê primeiro o que espera por ele", async ({ page }) => {
  await page.goto("/");
  await page
    .getByRole("link", { name: "Trocas (1 esperando você)" })
    .first()
    .click();
  await expect(page).toHaveTitle(/Trocas/);
  const cards = page.getByRole("article");
  await expect(cards).toHaveCount(2);
  await expect(cards.first()).toHaveAccessibleName("Bia pediu para você");

  const waiting = card(page, "Bia pediu para você");
  await expect(waiting).toContainText("Falta você aceitar");
  await expect(waiting).toContainText(
    "BiaSai de sáb, 26 dezEntra em dom, 27 dez",
  );
  await expect(waiting).toContainText(
    "VocêSai de dom, 27 dezEntra em sáb, 26 dez",
  );
  await expect(waiting.getByRole("listitem").nth(1)).toHaveText(
    "Você precisa aceitar",
  );
  await expect(waiting.locator('[aria-current="step"]')).toHaveText(
    "Você precisa aceitar",
  );

  const sent = card(page, "Você pediu para Caio");
  await expect(sent).toContainText("Falta o admin aprovar");
  await expect(sent).toContainText("Caio aceitou");
  await expect(sent).toContainText("Admin precisa aprovar");
  await expect(button(page, "Cancelar pedido")).toBeVisible();

  const days = ownDays(page).getByRole("listitem");
  await expect(days).toHaveCount(4);
  await expect(days.first()).toContainText("Sábado");
  await expect(days.first()).toContainText("Em troca");
  await expect(days.nth(1)).toContainText("Sexta-feira");
  await expect(days.nth(2)).toContainText("Em troca");
  await expect(
    ownDays(page).getByRole("button", { name: "Trocar sex, 25 dez" }),
  ).toBeVisible();
});

test("aceitar avisa e tira a contagem do menu", async ({ page, api }) => {
  await page.goto("/swaps");
  const waiting = card(page, "Bia pediu para você");
  await waiting.getByRole("button", { name: "Aceitar" }).click();
  await expect(
    page.getByText("Troca aceita. Falta o admin aprovar."),
  ).toBeVisible();
  await expect(waiting).toContainText("Falta o admin aprovar");
  await expect(waiting).toContainText("Você aceitou");
  await expect(waiting.getByRole("button")).toHaveCount(0);
  await expect(
    page.getByRole("link", { name: "Trocas", exact: true }).first(),
  ).toBeVisible();
  expect(api.writes.map(({ path }) => path)).toEqual(["/swaps/1/accept"]);
});

test("pede uma troca a partir de um dos próximos dias", async ({
  page,
  api,
}) => {
  await page.goto("/swaps");
  await ownDays(page)
    .getByRole("button", { name: "Trocar sex, 25 dez" })
    .click();
  const dialog = page.getByRole("dialog", { name: "Pedir troca" });
  const group = (name: string) => dialog.getByRole("group", { name });
  await expect(
    group("Você folga em").getByRole("radio", { name: "Sex, 25 dez" }),
  ).toBeChecked();
  await expect(
    group("Trocar com").getByRole("radio", { name: "Bia" }),
  ).toBeChecked();
  await group("Trocar com").getByRole("radio", { name: "Caio" }).click();
  await expect(
    group("E trabalha em").getByRole("radio", { name: "Sáb, 9 jan" }),
  ).toBeChecked();
  await group("E trabalha em")
    .getByRole("radio", { name: "Dom, 10 jan" })
    .click();
  await dialog.getByRole("button", { name: "Pedir troca" }).click();

  await expect(page.getByText("Troca pedida.")).toBeVisible();
  await expect(dialog).toBeHidden();
  expect(api.writes).toEqual([
    {
      path: "/swaps",
      body: {
        colleagueId: 4,
        requesterDate: "2026-12-25",
        colleagueDate: "2027-01-10",
      },
    },
  ]);
  await expect(card(page, "Você pediu para Caio").first()).toContainText(
    "Falta Caio aceitar",
  );
});

test("troca a folga de um dia útil por outro da mesma semana", async ({
  page,
  api,
}) => {
  api.swapOptions = {
    dates: ["2026-12-23"],
    colleagues: { "2026-12-23": [{ ...bia, dates: ["2026-12-22"] }] },
  };
  await page.goto("/swaps");
  await expect(ownDays(page)).toContainText(
    "dias úteis que dá para trocar por uma folga na mesma semana",
  );
  await ownDays(page)
    .getByRole("button", { name: "Trocar qua, 23 dez" })
    .click();
  const dialog = page.getByRole("dialog", { name: "Pedir troca" });
  await expect(
    dialog
      .getByRole("group", { name: "E trabalha em" })
      .getByRole("radio", { name: "Ter, 22 dez" }),
  ).toBeChecked();
  await dialog.getByRole("button", { name: "Pedir troca" }).click();
  await expect(page.getByText("Troca pedida.")).toBeVisible();
  expect(api.writes.at(-1)).toEqual({
    path: "/swaps",
    body: {
      colleagueId: 3,
      requesterDate: "2026-12-23",
      colleagueDate: "2026-12-22",
    },
  });
});

test("sem colega de folga no dia, não deixa pedir", async ({ page, api }) => {
  await page.goto("/swaps");
  await button(page, "Pedir troca").click();
  const dialog = page.getByRole("dialog", { name: "Pedir troca" });
  await dialog.getByRole("radio", { name: "Sáb, 2 jan" }).click();
  await expect(dialog).toContainText(
    "Ninguém de folga neste dia tem um fim de semana ou feriado para trocar com você.",
  );
  const submit = dialog.getByRole("button", { name: "Pedir troca" });
  await expect(submit).toHaveAttribute("aria-disabled", "true");
  await submit.press("Enter");
  await expect(dialog).toBeVisible();
  expect(api.writes).toEqual([]);
});

test("as concluídas dizem o que aconteceu", async ({ page }) => {
  await page.goto("/swaps");
  await page.getByRole("radio", { name: "Concluídas" }).click();
  const done = card(page, "Você pediu para Bia");
  await expect(done).toContainText("Aprovada");
  await expect(done).toContainText("Saiu de sáb, 12 dez");
  await expect(done).toContainText("Admin aprovou");
  await expect(done.getByRole("button")).toHaveCount(0);
});

test("o admin aprova e a escala é recarregada", async ({ page, api }) => {
  api.account = { ...admin };
  api.swaps = [{ ...toCaio, actions: ["APPROVE", "REJECT"] }];
  await page.goto("/swaps");
  const pending = card(page, "Ana pediu para Caio");
  await expect(pending).toContainText("Falta você aprovar");
  await expect(pending).toContainText("Você precisa aprovar");
  await expect(ownDays(page)).toHaveCount(0);
  await pending.getByRole("button", { name: "Aprovar" }).click();
  await expect(
    page.getByText("Troca aprovada. A escala já mudou."),
  ).toBeVisible();
  await expect(page.getByText("Nenhuma troca em aberto")).toBeVisible();
  await page.getByRole("radio", { name: "Concluídas" }).click();
  await expect(card(page, "Ana pediu para Caio")).toContainText("Você aprovou");
});

test("uma troca que deixou de valer explica o motivo", async ({
  page,
  api,
}) => {
  await page.goto("/swaps");
  api.swapError = {
    status: 409,
    code: "SWAP_INVALIDATED",
    detail: "A escala mudou em um dos dias, e a troca deixou de valer.",
  };
  await card(page, "Bia pediu para você")
    .getByRole("button", { name: "Aceitar" })
    .click();
  await expect(
    page.getByText("A escala mudou em um dos dias, e a troca deixou de valer."),
  ).toBeVisible();
  await expect(card(page, "Bia pediu para você")).toHaveCount(0);
  await page.getByRole("radio", { name: "Concluídas" }).click();
  await expect(card(page, "Bia pediu para você")).toContainText(
    "Deixou de valer",
  );
});

test("o Início mostra as trocas e deixa responder ali", async ({ page }) => {
  await page.goto("/");
  const panel = page.getByRole("region", { name: "Trocas" });
  const items = panel.getByRole("listitem");
  await expect(items).toHaveCount(3);
  await expect(items.first()).toContainText("Bia e você");
  await expect(items.first()).toContainText("Sáb, 26 dez por dom, 27 dez");
  await expect(items.nth(1)).not.toContainText("Cancelar pedido");
  await items.first().getByRole("button", { name: "Recusar" }).click();
  await expect(page.getByText("Troca recusada.")).toBeVisible();
  await panel.getByRole("link", { name: "Ver todas" }).click();
  await expect(page).toHaveURL(/\/swaps$/);
});

test("sem trocas, diz como pedir uma", async ({ page, api }) => {
  api.swaps = [];
  await page.goto("/swaps");
  await expect(page.getByText("Nenhuma troca em aberto")).toBeVisible();
  await expect(
    page.getByText("Para trocar um dia, escolha um dos seus próximos"),
  ).toBeVisible();
  await page.goto("/");
  await expect(page.getByRole("region", { name: "Trocas" })).toContainText(
    "Nenhuma troca por enquanto.",
  );
});

test("uma troca que sai da lista não esconde outra na página seguinte", async ({
  page,
  api,
}) => {
  api.swaps = Array.from({ length: 25 }, (_, index) =>
    swap({ id: index + 10, requesterDate: `2027-01-${10 + (index % 18)}` }),
  );
  await page.goto("/swaps");
  await expect(page.getByRole("article")).toHaveCount(20);
  // A primeira troca deixa de estar aberta antes de pedir a página seguinte.
  api.swaps[0].status = "CANCELLED";
  await button(page, "Mostrar mais").click();
  await expect(page.getByRole("article")).toHaveCount(25);
  expect(api.swapQueries).toEqual(["?state=open", "?state=open&after=29"]);
});

for (const colorScheme of ["light", "dark"] as const) {
  test(`cabe na tela e é acessível no tema ${colorScheme}`, async ({
    page,
    api,
  }) => {
    await page.emulateMedia({ colorScheme, reducedMotion: "reduce" });
    for (const account of [ana, admin]) {
      api.account = { ...account };
      await page.goto("/swaps");
      await expect(page.getByRole("article").first()).toBeVisible();
      if (account === ana) {
        await expect(ownDays(page).getByRole("listitem").first()).toBeVisible();
      }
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
    api.account = { ...ana };
    await page.goto("/swaps");
    await button(page, "Pedir troca").click();
    await expect(page.getByRole("radio", { name: "Bia" })).toBeVisible();
    const { violations } = await new AxeBuilder({ page }).analyze();
    expect(violations).toEqual([]);
  });
}
