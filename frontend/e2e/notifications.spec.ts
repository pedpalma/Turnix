import AxeBuilder from "@axe-core/playwright";
import { expect, test as base, type Page } from "@playwright/test";

import { admin, ana, FakeApi, type Notification } from "./fake-api";

const notification = (
  values: Partial<Notification> & Pick<Notification, "id" | "text">,
): Notification => ({
  type: "SWAP_REQUESTED",
  link: "/swaps",
  read: false,
  createdAt: "2026-12-17T15:00:00Z",
  ...values,
});

const notifications = () => [
  notification({
    id: 3,
    type: "SCHEDULE_CHANGED",
    text: "A gerência mudou sua escala no dia 19/12 (sábado).",
    link: "/schedule?month=2026-12&day=2026-12-19",
  }),
  notification({
    id: 2,
    text: "Bia pede para você trabalhar no dia 26/12 (sábado) e folgar no dia 27/12 (domingo).",
    createdAt: "2026-12-16T12:05:00Z",
  }),
  notification({
    id: 1,
    type: "MONTH_PUBLISHED",
    text: "A escala de dezembro de 2026 foi publicada.",
    link: "/schedule?month=2026-12",
    read: true,
    createdAt: "2026-12-12T13:00:00Z",
  }),
];

const test = base.extend<{ api: FakeApi }>({
  api: [
    async ({ page }, use) => {
      const api = new FakeApi();
      api.account = { ...ana };
      api.notifications = notifications();
      await api.install(page);
      // Quinta-feira.
      await page.clock.setFixedTime("2026-12-17T15:00:00Z");
      await use(api);
    },
    { auto: true },
  ],
});

const bell = (page: Page) =>
  page.getByRole("button", { name: /^Avisos/ }).first();
const panel = (page: Page) => page.getByRole("dialog", { name: "Avisos" });

test("abrir o sininho mostra os avisos e marca como lidos", async ({
  page,
  api,
}) => {
  await page.goto("/");
  await expect(bell(page)).toHaveAccessibleName("Avisos, 2 por ler");
  await bell(page).click();

  const items = panel(page).getByRole("link");
  await expect(items).toHaveCount(3);
  await expect(items.first()).toHaveAccessibleName(
    "Novo: A gerência mudou sua escala no dia 19/12 (sábado). hoje, 12:00",
  );
  await expect(items.nth(1)).toContainText("ontem, 09:05");
  await expect(items.nth(2)).toHaveAccessibleName(
    "A escala de dezembro de 2026 foi publicada. 12 dez, 10:00",
  );
  await expect
    .poll(() => api.writes.map(({ path, body }) => ({ path, body })))
    .toContainEqual({ path: "/notifications/read", body: { upTo: 3 } });
  // Continuam destacados enquanto o sininho está aberto.
  await expect(bell(page)).toHaveAccessibleName("Avisos");
  await expect(items.nth(1)).toContainText("Novo:");

  await page.keyboard.press("Escape");
  await expect(panel(page)).toBeHidden();
  await expect(bell(page)).toBeFocused();
  await bell(page).click();
  await expect(panel(page).getByText("Novo:")).toHaveCount(0);
});

test("o aviso leva à página do assunto", async ({ page }) => {
  await page.goto("/swaps");
  await bell(page).click();
  await panel(page)
    .getByRole("link", { name: /mudou sua escala/ })
    .click();
  await expect(page).toHaveURL("/schedule?month=2026-12&day=2026-12-19");
  await expect(panel(page)).toBeHidden();
});

test("sem avisos, o sininho diz isso", async ({ page, api }) => {
  api.notifications = [];
  await page.goto("/");
  await expect(bell(page)).toHaveAccessibleName("Avisos");
  await bell(page).click();
  await expect(panel(page)).toContainText("Nenhum aviso por enquanto.");
  expect(api.writes).toEqual([]);
});

test("mais de nove por ler aparecem como 9+", async ({ page, api }) => {
  api.notifications = Array.from({ length: 12 }, (_, index) =>
    notification({ id: 12 - index, text: `Aviso ${12 - index}` }),
  );
  await page.goto("/");
  await expect(bell(page)).toHaveAccessibleName("Avisos, 12 por ler");
  await expect(bell(page)).toContainText("9+");
});

test("um aviso novo chega sozinho e atualiza as telas", async ({
  page,
  api,
}) => {
  api.notifications = [];
  await page.clock.install({ time: "2026-12-17T15:00:00Z" });
  await page.goto("/swaps");
  await expect(page.getByText("Nenhuma troca em aberto")).toBeVisible();

  api.notifications = notifications().slice(1, 2);
  api.swaps = [
    {
      id: 1,
      status: "PENDING_COLLEAGUE",
      requester: { employeeId: 3, name: "Bia" },
      colleague: { employeeId: 2, name: "Ana" },
      requesterDate: "2026-12-26",
      colleagueDate: "2026-12-27",
      createdAt: "2026-12-17T15:00:00Z",
      answeredAt: null,
      decidedAt: null,
      actions: ["ACCEPT", "REJECT"],
    },
  ];
  await page.clock.runFor(61_000);
  await expect(bell(page)).toHaveAccessibleName("Avisos, 1 por ler");
  await expect(
    page.getByRole("article", { name: "Bia pediu para você" }),
  ).toBeVisible();
});

test("a consulta periódica sem ninguém usando o site não renova a sessão", async ({
  page,
}) => {
  await page.clock.install({ time: "2026-12-17T15:00:00Z" });
  const background = new Map<string, string | undefined>();
  page.on("request", (request) => {
    const { pathname } = new URL(request.url());
    if (pathname.startsWith("/api/v1/")) {
      background.set(pathname, request.headers()["x-background-request"]);
    }
  });
  await page.goto("/");
  await expect(bell(page)).toBeVisible();
  expect(background.get("/api/v1/auth/me")).toBeUndefined();

  background.delete("/api/v1/notifications");
  await page.clock.runFor(61_000);
  await expect.poll(() => background.get("/api/v1/notifications")).toBe("true");

  await page.getByRole("link", { name: "Trocas" }).first().click();
  await expect.poll(() => background.has("/api/v1/swaps")).toBe(true);
  expect(background.get("/api/v1/swaps")).toBeUndefined();
});

for (const colorScheme of ["light", "dark"] as const) {
  test(`o sininho é acessível no tema ${colorScheme === "light" ? "claro" : "escuro"}`, async ({
    page,
    api,
  }) => {
    await page.emulateMedia({ colorScheme, reducedMotion: "reduce" });
    for (const account of [ana, admin]) {
      api.account = { ...account };
      api.notifications = notifications();
      await page.goto("/");
      await bell(page).click();
      await expect(panel(page).getByRole("link")).toHaveCount(3);
      await panel(page).getByRole("link").first().hover();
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
