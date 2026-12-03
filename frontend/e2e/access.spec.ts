import AxeBuilder from "@axe-core/playwright";
import { expect, test as base, type Page } from "@playwright/test";

import { admin, ana, FakeApi } from "./fake-api";

const test = base.extend<{ api: FakeApi }>({
  api: [
    async ({ page }, use) => {
      const api = new FakeApi();
      await api.install(page);
      await use(api);
    },
    { auto: true },
  ],
});

const heading = (page: Page, name: string) =>
  page.getByRole("heading", { level: 1, name });
const field = (page: Page, name: string) =>
  page.getByRole("textbox", { name, exact: true });
const button = (page: Page, name: string) =>
  page.getByRole("button", { name, exact: true });

async function login(page: Page, password: string) {
  await field(page, "Usuário").fill(ana.username);
  await field(page, "Senha").fill(password);
  await button(page, "Entrar").click();
}

test.describe("login", () => {
  test("quem não entrou vai para o login, e depois para o início", async ({
    page,
    api,
  }) => {
    await page.goto("/account");
    await expect(page).toHaveURL("/login");
    await expect(page).toHaveTitle("Entrar | Turnix");

    await login(page, api.password);
    await expect(page).toHaveURL("/");
    await expect(heading(page, "Olá, Ana")).toBeVisible();
  });

  test("a senha errada mostra o erro e mantém o que foi digitado", async ({
    page,
  }) => {
    await page.goto("/login");
    await login(page, "outra-senha");
    await expect(page.getByText("Usuário ou senha incorretos.")).toBeVisible();
    await expect(field(page, "Usuário")).toHaveValue(ana.username);
    await expect(page).toHaveURL("/login");
  });

  test("os campos vazios são apontados, com o foco no primeiro", async ({
    page,
  }) => {
    await page.goto("/login");
    await button(page, "Entrar").click();
    await expect(field(page, "Usuário")).toHaveAccessibleDescription(
      "Informe o usuário.",
    );
    await expect(field(page, "Senha")).toHaveAccessibleDescription(
      "Informe a senha.",
    );
    await expect(field(page, "Usuário")).toBeFocused();
  });

  test("a senha pode ser mostrada e escondida", async ({ page }) => {
    await page.goto("/login");
    await field(page, "Senha").fill("segredo");
    await expect(field(page, "Senha")).toHaveAttribute("type", "password");
    await button(page, "Mostrar senha").click();
    await expect(field(page, "Senha")).toHaveAttribute("type", "text");
    await button(page, "Ocultar senha").click();
    await expect(field(page, "Senha")).toHaveAttribute("type", "password");
  });

  test("quem já entrou não vê o login", async ({ page, api }) => {
    api.account = { ...ana };
    await page.goto("/login");
    await expect(page).toHaveURL("/");
  });
});

test.describe("primeiro acesso", () => {
  test.beforeEach(({ api }) => {
    api.account = { ...ana, mustChangePassword: true };
  });

  test("a senha provisória só leva à criação da senha", async ({
    page,
    api,
  }) => {
    await page.goto("/account");
    await expect(page).toHaveURL("/first-access");

    await field(page, "Nova senha").fill("minha-senha");
    await field(page, "Repita a nova senha").fill("minha-senha");
    await button(page, "Salvar e entrar").click();
    await expect(page).toHaveURL("/");
    expect(api.writes).toEqual([
      { path: "/auth/password", body: { newPassword: "minha-senha" } },
    ]);
  });

  test("as senhas diferentes não são enviadas", async ({ page, api }) => {
    await page.goto("/first-access");
    await field(page, "Nova senha").fill("minha-senha");
    await field(page, "Repita a nova senha").fill("outra-senha");
    await button(page, "Salvar e entrar").click();
    const confirmation = field(page, "Repita a nova senha");
    await expect(confirmation).toHaveAccessibleDescription(
      "As duas senhas não são iguais.",
    );
    await expect(confirmation).toBeFocused();
    expect(api.writes).toEqual([]);
  });

  test("se a resposta se perder depois de criar a senha, segue para o início", async ({
    page,
    api,
  }) => {
    api.dropNextResponse = true;
    await page.goto("/first-access");
    await field(page, "Nova senha").fill("minha-senha");
    await field(page, "Repita a nova senha").fill("minha-senha");
    await button(page, "Salvar e entrar").click();
    await expect(page).toHaveURL("/");
  });

  test("é possível sair sem criar a senha", async ({ page }) => {
    await page.goto("/first-access");
    await button(page, "Sair").click();
    await expect(page).toHaveURL("/login");
  });
});

test.describe("conta", () => {
  test.beforeEach(({ api }) => {
    api.account = { ...ana };
  });

  test("quem já criou a senha não vê o primeiro acesso", async ({ page }) => {
    await page.goto("/first-access");
    await expect(page).toHaveURL("/");
  });

  test("a senha digitada some ao sair da página", async ({ page }) => {
    await page.goto("/account");
    await field(page, "Senha atual").fill("segredo");
    await button(page, "Mostrar senha atual").click();
    await page.getByRole("link", { name: "Início" }).click();
    await expect(heading(page, "Olá, Ana")).toBeVisible();

    await page.getByRole("link", { name: "Sua conta, Ana" }).click();
    await expect(field(page, "Senha atual")).toHaveValue("");
    await expect(field(page, "Senha atual")).toHaveAttribute(
      "type",
      "password",
    );
  });

  test("a conta trocada em outra aba não herda o que foi digitado", async ({
    page,
    api,
  }) => {
    await page.goto("/account");
    await field(page, "Senha atual").fill("segredo");
    api.account = { ...admin };
    await page.evaluate(() =>
      document.dispatchEvent(new Event("visibilitychange", { bubbles: true })),
    );
    await expect(heading(page, "admin")).toBeVisible();
    await expect(field(page, "Senha atual")).toHaveValue("");
  });

  test("outra conta entra em seguida, sem recarregar a página", async ({
    page,
    api,
  }) => {
    await page.goto("/account");
    await button(page, "Sair").click();
    await field(page, "Usuário").fill(admin.username);
    await field(page, "Senha").fill(api.password);
    await button(page, "Entrar").click();
    await expect(heading(page, "Olá, admin")).toBeVisible();
    await page.getByRole("link", { name: "Sua conta, admin" }).click();
    await expect(heading(page, "admin")).toBeVisible();
    await expect(page.getByText("ana.souza")).toHaveCount(0);
  });

  test("a senha recriada pelo admin leva ao primeiro acesso", async ({
    page,
    api,
  }) => {
    await page.goto("/account");
    await field(page, "Nova senha").fill("minha-senha");
    await field(page, "Repita a nova senha").fill("minha-senha");
    api.resetElsewhere = true;
    await button(page, "Trocar senha").click();
    await expect(page).toHaveURL("/first-access");
  });

  test("o menu leva à conta e de volta ao início", async ({ page }) => {
    await page.goto("/");
    const home = page
      .getByRole("navigation", { name: "Principal" })
      .getByRole("link", { name: "Início" });
    await expect(home).toHaveAttribute("aria-current", "page");

    await page.getByRole("link", { name: "Sua conta, Ana" }).click();
    await expect(heading(page, "Ana")).toBeVisible();
    await expect(page.getByText("Usuário ana.souza")).toBeVisible();
    await expect(home).not.toHaveAttribute("aria-current");

    await home.click();
    await expect(heading(page, "Olá, Ana")).toBeVisible();
  });

  test("a conta de admin, sem nome na escala, aparece pelo usuário", async ({
    page,
    api,
  }) => {
    api.account = { ...admin };
    await page.goto("/");
    await expect(heading(page, "Olá, admin")).toBeVisible();
    await page.getByRole("link", { name: "Sua conta, admin" }).click();
    await expect(heading(page, "admin")).toBeVisible();
    await expect(
      page.getByText("Conta de administrador, usuário admin"),
    ).toBeVisible();
  });

  test("a senha é trocada, e os campos ficam vazios", async ({ page, api }) => {
    await page.goto("/account");
    await field(page, "Senha atual").fill("errada");
    await field(page, "Nova senha").fill("minha-senha");
    await field(page, "Repita a nova senha").fill("minha-senha");
    await button(page, "Trocar senha").click();
    await expect(field(page, "Senha atual")).toHaveAccessibleDescription(
      "A senha atual está incorreta.",
    );

    await field(page, "Senha atual").fill(api.password);
    await button(page, "Trocar senha").click();
    await expect(page.getByText("Senha trocada.")).toBeVisible();
    await expect(field(page, "Senha atual")).toHaveValue("");
    await expect(field(page, "Nova senha")).toHaveValue("");
    expect(api.password).toBe("minha-senha");
  });

  test("sair encerra a sessão", async ({ page, api }) => {
    await page.goto("/account");
    await button(page, "Sair").click();
    await expect(page).toHaveURL("/login");
    expect(api.account).toBeNull();

    await page.goto("/");
    await expect(page).toHaveURL("/login");
  });

  test("a sessão encerrada em outro lugar leva ao login", async ({
    page,
    api,
  }) => {
    await page.goto("/account");
    await field(page, "Senha atual").fill(api.password);
    await field(page, "Nova senha").fill("minha-senha");
    await field(page, "Repita a nova senha").fill("minha-senha");
    api.account = null;
    await button(page, "Trocar senha").click();
    await expect(page).toHaveURL("/login");
  });
});

test("com a API fora do ar, mostra o erro e permite tentar de novo", async ({
  page,
  api,
}) => {
  api.account = { ...ana };
  api.available = false;
  await page.goto("/");
  await expect(
    page.getByText("Não foi possível falar com o servidor."),
  ).toBeVisible();

  const retry = button(page, "Tentar de novo");
  await retry.focus();
  await page.keyboard.press("Enter");
  await expect(button(page, "Tentando…")).toBeFocused();
  await expect(retry).toBeFocused();

  api.available = true;
  await page.keyboard.press("Enter");
  await expect(heading(page, "Olá, Ana")).toBeVisible();
});

const screens = [
  { path: "/login", title: "Entrar", account: null },
  {
    path: "/first-access",
    title: "Crie sua senha",
    account: { ...ana, mustChangePassword: true },
  },
  { path: "/", title: "Olá, Ana", account: ana },
  { path: "/account", title: "Ana", account: ana },
];

for (const { path, title, account } of screens) {
  for (const colorScheme of ["light", "dark"] as const) {
    test(`${path} é acessível e cabe na tela, no tema ${colorScheme}`, async ({
      page,
      api,
    }) => {
      api.account = account && { ...account };
      await page.emulateMedia({ colorScheme, reducedMotion: "reduce" });
      await page.goto(path);
      await expect(heading(page, title)).toBeVisible();

      const { violations } = await new AxeBuilder({ page }).analyze();
      expect(violations).toEqual([]);
      const overflow = await page.evaluate(
        () => document.documentElement.scrollWidth - window.innerWidth,
      );
      expect(overflow).toBeLessThanOrEqual(0);
    });
  }
}
