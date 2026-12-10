import AxeBuilder from "@axe-core/playwright";
import { expect, test as base, type Page } from "@playwright/test";

import { admin, ana, drawnPassword, FakeApi } from "./fake-api";

const test = base.extend<{ api: FakeApi }>({
  api: [
    async ({ page }, use) => {
      const api = new FakeApi();
      api.account = { ...admin };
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
const dialog = (page: Page, name: string) =>
  page.getByRole("dialog", { name, exact: true });
const row = (page: Page, text: string) =>
  page.getByRole("listitem").filter({ hasText: text });

function returnToTab(page: Page) {
  return page.evaluate(() =>
    document.dispatchEvent(new Event("visibilitychange", { bubbles: true })),
  );
}

test.describe("acesso à tela", () => {
  test("o admin chega pelo menu e vê as contas", async ({ page, api }) => {
    api.managed[1].mustChangePassword = true;
    await page.goto("/");
    await page.getByRole("link", { name: "Gerência" }).click();
    await expect(page).toHaveTitle("Gerência | Turnix");
    await expect(heading(page, "Gerência")).toBeVisible();
    await expect(page.getByText("1 na escala")).toBeVisible();
    await expect(row(page, "ana.souza")).toContainText(
      "Falta o primeiro acesso",
    );
    await expect(row(page, "admin")).toContainText("Administrador");
  });

  test("o funcionário não vê o item no menu e volta ao início", async ({
    page,
    api,
  }) => {
    api.account = { ...ana };
    const requests: string[] = [];
    page.on("request", (request) => requests.push(request.url()));
    await page.goto("/admin");
    await expect(page).toHaveURL("/");
    await expect(heading(page, "Olá, Ana")).toBeVisible();
    await expect(page.getByRole("link", { name: "Gerência" })).toHaveCount(0);
    expect(requests.filter((url) => url.includes("/accounts"))).toEqual([]);
  });

  test("a lista que não carregou pode ser pedida de novo", async ({
    page,
    api,
  }) => {
    await page.goto("/");
    await expect(heading(page, "Olá, admin")).toBeVisible();
    api.available = false;
    await page.getByRole("link", { name: "Gerência" }).click();
    // A página anterior continua montada, escondida, e pode ter o próprio erro.
    await expect(
      page
        .getByText("Não foi possível falar com o servidor.")
        .filter({ visible: true }),
    ).toHaveCount(5);
    api.available = true;
    await button(page, "Tentar de novo").first().click();
    await expect(row(page, "ana.souza")).toBeVisible();
  });

  test("a senha recriada por outro admin leva ao primeiro acesso", async ({
    page,
    api,
  }) => {
    await page.goto("/");
    await expect(heading(page, "Olá, admin")).toBeVisible();
    api.account!.mustChangePassword = true;
    await page.getByRole("link", { name: "Gerência" }).click();
    await expect(page).toHaveURL("/first-access");
  });

  test("os dados de uma conta não passam para a próxima", async ({
    page,
    api,
  }) => {
    await page.goto("/admin");
    await expect(row(page, "ana.souza")).toBeVisible();

    // Outra aba entrou com outro admin, e a nova lista ainda não chegou.
    api.account = { ...admin, id: 9, username: "outro.admin" };
    let release = () => {};
    const held = new Promise<void>((resolve) => (release = resolve));
    await page.route("**/api/v1/accounts", async (route) => {
      await held;
      await route.fallback();
    });
    await returnToTab(page);
    await expect(
      page.getByRole("link", { name: "Sua conta, outro.admin" }),
    ).toBeVisible();
    await expect(page.getByText("ana.souza")).toHaveCount(0);
    release();
    await expect(row(page, "ana.souza")).toBeVisible();
  });
});

test("a conta trocada em outra janela, sem permissão, sai da gerência", async ({
  page,
  api,
}) => {
  await page.goto("/admin");
  await button(page, "Editar Ana").click();
  api.account = { ...ana };
  await button(page, "Salvar").click();
  await expect(page).toHaveURL("/");
  await expect(heading(page, "Olá, Ana")).toBeVisible();
  await expect(dialog(page, "Editar Ana")).toHaveCount(0);
});

test.describe("criar conta", () => {
  test.beforeEach(async ({ page }) => {
    await page.goto("/admin");
    await button(page, "Adicionar conta").click();
  });

  test("a senha sorteada aparece uma única vez", async ({ page, api }) => {
    await field(page, "Nome").fill("José Carlos");
    await field(page, "Sobrenome").fill("da Conceição");
    await expect(field(page, "Usuário")).toHaveValue("jose.conceicao");
    await button(page, "Criar conta").click();

    const access = dialog(page, "Acesso de José Carlos");
    await expect(access.getByText(drawnPassword)).toBeVisible();
    await expect(access.getByText("jose.conceicao")).toBeVisible();
    await expect(button(page, "Copiar acesso")).toBeFocused();
    expect(api.writes).toEqual([
      {
        path: "/accounts",
        body: {
          role: "EMPLOYEE",
          username: "jose.conceicao",
          name: "José Carlos",
          fixedDayOff: null,
          provisionalPassword: "",
        },
      },
    ]);

    // Um clique fora não descarta a senha.
    await page.mouse.click(5, 5);
    await expect(access.getByText(drawnPassword)).toBeVisible();

    await button(page, "Concluir").click();
    await expect(page.getByText(drawnPassword)).toHaveCount(0);
    await expect(button(page, "Adicionar conta")).toBeFocused();
    await expect(row(page, "jose.conceicao")).toContainText(
      "Falta o primeiro acesso",
    );
    await expect(page.getByText("2 na escala")).toBeVisible();
  });

  test("o usuário digitado não é trocado pela sugestão", async ({ page }) => {
    await field(page, "Nome").fill("Bia");
    await field(page, "Usuário").fill("beatriz");
    await field(page, "Sobrenome").fill("Lima");
    await expect(field(page, "Usuário")).toHaveValue("beatriz");
  });

  test("a conta de admin não tem nome", async ({ page, api }) => {
    await button(page, "Criar conta").click();
    await expect(field(page, "Nome")).toBeFocused();
    await expect(field(page, "Usuário")).toHaveAccessibleDescription(
      "Informe o usuário.",
    );

    await page.getByRole("radio", { name: "Administrador" }).check();
    await expect(page.getByText(/^Informe o/)).toHaveCount(0);
    await expect(field(page, "Nome")).toHaveCount(0);
    await field(page, "Usuário").fill("plantao");
    await field(page, "Senha provisória").fill("curta");
    await button(page, "Criar conta").click();
    await expect(field(page, "Senha provisória")).toBeFocused();
    await field(page, "Senha provisória").fill("provisoria-1");
    await button(page, "Criar conta").click();
    await expect(
      dialog(page, "Acesso de plantao").getByText("provisoria-1"),
    ).toBeVisible();
    expect(api.writes.at(-1)?.body).toEqual({
      role: "ADMIN",
      username: "plantao",
      provisionalPassword: "provisoria-1",
    });
  });

  test("a janela não fecha enquanto a senha não chega", async ({
    page,
    api,
  }) => {
    let release = () => {};
    api.writeDelay = new Promise((resolve) => (release = resolve));
    await field(page, "Nome").fill("Bia");
    await button(page, "Criar conta").click();
    await expect(button(page, "Criando…")).toBeVisible();
    await page.keyboard.press("Escape");
    await button(page, "Cancelar").click();
    await button(page, "Criando…").click();
    release();
    await expect(
      dialog(page, "Acesso de Bia").getByText(drawnPassword),
    ).toBeVisible();
    expect(api.writes).toHaveLength(1);
  });

  test("a janela some ao voltar à página anterior", async ({ page }) => {
    await button(page, "Cancelar").click();
    await page.getByRole("link", { name: "Início" }).click();
    await expect(heading(page, "Olá, admin")).toBeVisible();
    await page.getByRole("link", { name: "Gerência" }).click();
    await button(page, "Adicionar conta").click();
    await field(page, "Nome").fill("Bia");
    await page.goBack();
    await expect(heading(page, "Olá, admin")).toBeVisible();
    await expect(page.getByRole("dialog")).toHaveCount(0);
    await page.goForward();
    await expect(heading(page, "Gerência")).toBeVisible();
    await expect(page.getByRole("dialog")).toHaveCount(0);
  });
});

test("o acesso pode ser copiado", async ({ page, context, browserName }) => {
  test.skip(browserName !== "chromium", "só o Chromium permite ler o copiado");
  await context.grantPermissions(["clipboard-read", "clipboard-write"]);
  await page.goto("/admin");
  await button(page, "Nova senha para Ana").click();
  await button(page, "Criar senha").click();
  await button(page, "Copiar acesso").click();
  await expect(page.getByText("Copiado.")).toBeVisible();
  expect(await page.evaluate(() => navigator.clipboard.readText())).toBe(
    `Usuário: ana.souza\nSenha provisória: ${drawnPassword}`,
  );
});

test.describe("conta existente", () => {
  test.beforeEach(({ page }) => page.goto("/admin"));

  test("recebe outra senha provisória", async ({ page, api }) => {
    await button(page, "Nova senha para Ana").click();
    await button(page, "Criar senha").click();
    await expect(
      dialog(page, "Acesso de Ana").getByText(drawnPassword),
    ).toBeVisible();
    await button(page, "Concluir").click();
    await expect(row(page, "ana.souza")).toContainText(
      "Falta o primeiro acesso",
    );
    expect(api.writes.map(({ path }) => path)).toEqual([
      "/accounts/2/password",
    ]);
  });

  test("não perde a senha com um clique duplo no envio", async ({ page }) => {
    for (const side of ["left", "right"]) {
      await button(page, "Nova senha para Ana").click();
      await page.waitForTimeout(300); // Fim da animação, para medir a posição.
      const box = (await button(page, "Criar senha").boundingBox())!;
      const x = side === "left" ? box.x + 4 : box.x + box.width - 4;
      const y = box.y + box.height / 2;
      await page.mouse.click(x, y);
      await expect(page.getByText(drawnPassword)).toBeVisible();
      await page.mouse.click(x, y);
      await page.waitForTimeout(300);
      await expect(page.getByText(drawnPassword)).toBeVisible();
      await button(page, "Concluir").click();
      await expect(dialog(page, "Acesso de Ana")).toHaveCount(0);
    }
  });

  test("desativada por outro admin mostra o erro e não perde o foco", async ({
    page,
    api,
  }) => {
    await button(page, "Nova senha para Ana").click();
    api.managed[1].active = false;
    await button(page, "Criar senha").click();
    await expect(
      page.getByText("Reative a conta antes de criar outra senha."),
    ).toBeVisible();
    await expect(page.getByText("Desativada", { exact: true })).toBeAttached();
    await button(page, "Cancelar").click();
    await expect(button(page, "Adicionar conta")).toBeFocused();
  });

  test("muda de nome e de usuário", async ({ page }) => {
    await button(page, "Editar Ana").click();
    await field(page, "Usuário").fill("admin");
    await button(page, "Salvar").click();
    await expect(field(page, "Usuário")).toBeFocused();
    await expect(page.getByText("O usuário admin já existe.")).toBeVisible();

    await field(page, "Nome na escala").fill("Ana Clara");
    await field(page, "Usuário").fill("ana.clara");
    await button(page, "Salvar").click();
    await expect(page.getByText("Conta salva.")).toBeVisible();
    await expect(dialog(page, "Editar Ana")).toHaveCount(0);
    await expect(row(page, "ana.clara")).toContainText("Ana Clara");
  });

  test("é desativada depois de confirmar, e reativada", async ({
    page,
    api,
  }) => {
    await button(page, "Editar Ana").click();
    await button(page, "Desativar conta").click();
    await expect(dialog(page, "Desativar Ana?")).toBeVisible();
    await expect(button(page, "Cancelar")).toBeFocused();
    expect(api.writes).toEqual([]);

    await button(page, "Desativar").click();
    await expect(page.getByText("Conta desativada.")).toBeVisible();
    await expect(row(page, "ana.souza")).toContainText("Desativada");
    await expect(page.getByText("0 na escala")).toBeVisible();
    await expect(button(page, "Nova senha para Ana")).toHaveCount(0);
    await expect(button(page, "Reativar Ana")).toBeFocused();

    await page.keyboard.press("Enter");
    await expect(page.getByText("Conta reativada")).toBeVisible();
    await expect(button(page, "Editar Ana")).toBeFocused();
  });

  test("que não pôde ser reativada mostra o erro", async ({ page, api }) => {
    api.managed[1].active = false;
    for (let id = 3; id < 23; id++) {
      api.managed.push({ ...api.managed[0], id, username: `admin.${id}` });
    }
    await page.reload();
    await expect(button(page, "Reativar Ana")).toBeVisible();
    api.available = false;
    await button(page, "Reativar Ana").click();
    await expect(
      page.getByText("Não foi possível falar com o servidor."),
    ).toBeInViewport();
    await expect(row(page, "ana.souza")).toBeVisible();
  });
});

test("o aviso tem fundo próprio e não bloqueia o que está ao lado", async ({
  page,
}) => {
  await page.goto("/admin");
  await button(page, "Editar Ana").click();
  await button(page, "Salvar").click();
  await expect(dialog(page, "Editar Ana")).toHaveCount(0);
  const toast = dialog(page, "Conta salva.");
  await expect(toast).toHaveCSS("background-color", "rgb(17, 24, 39)");
  const blocked = await toast.evaluate((element) => {
    const { top, height } = element.getBoundingClientRect();
    const beside = document.elementFromPoint(20, top + height / 2);
    return element.parentElement!.contains(beside);
  });
  expect(blocked).toBe(false);
});

test("o admin muda o próprio usuário, mas não se desativa", async ({
  page,
}) => {
  await page.goto("/admin");
  await expect(button(page, "Editar admin")).toBeVisible();
  await expect(button(page, "Nova senha para admin")).toHaveCount(0);
  await button(page, "Editar admin").click();
  await expect(field(page, "Nome na escala")).toHaveCount(0);
  await expect(button(page, "Desativar conta")).toHaveCount(0);

  await field(page, "Usuário").fill("gestao");
  await button(page, "Salvar").click();
  await expect(page.getByText("Conta salva.")).toBeVisible();
  await expect(dialog(page, "Editar admin")).toHaveCount(0);
  await expect(
    page.getByRole("link", { name: "Sua conta, gestao" }),
  ).toBeVisible();
  await expect(button(page, "Editar gestao")).toBeFocused();
});

for (const colorScheme of ["light", "dark"] as const) {
  test(`a tela e as janelas são acessíveis e cabem na tela, no tema ${colorScheme}`, async ({
    page,
    api,
  }) => {
    api.managed.push(
      {
        id: 3,
        username: "bia.lima",
        name: "Bia",
        role: "EMPLOYEE",
        active: false,
        mustChangePassword: false,
      },
      {
        id: 4,
        username: "administrador.com.usuario.bem.comprido.para.caber.na.tela",
        name: null,
        role: "ADMIN",
        active: true,
        mustChangePassword: true,
      },
    );
    await page.emulateMedia({ colorScheme, reducedMotion: "reduce" });
    await page.goto("/admin");
    await expect(row(page, "bia.lima")).toBeVisible();
    await check(page);

    await button(page, "Adicionar conta").click();
    await expect(dialog(page, "Adicionar conta")).toBeVisible();
    await check(page);

    await field(page, "Nome").fill("Caio");
    await button(page, "Criar conta").click();
    await expect(dialog(page, "Acesso de Caio")).toBeVisible();
    await check(page);
    await button(page, "Concluir").click();

    await button(page, "Editar Ana").click();
    await expect(dialog(page, "Editar Ana")).toBeVisible();
    await check(page);

    await button(page, "Salvar").click();
    await expect(dialog(page, "Editar Ana")).toHaveCount(0);
    await expect(page.getByText("Conta salva.")).toBeVisible();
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
