import type { Page, Route } from "@playwright/test";

export type Account = {
  username: string;
  name: string | null;
  role: "ADMIN" | "EMPLOYEE";
  mustChangePassword: boolean;
};

export const ana: Account = {
  username: "ana.souza",
  name: "Ana",
  role: "EMPLOYEE",
  mustChangePassword: false,
};

export const admin: Account = {
  username: "admin",
  name: null,
  role: "ADMIN",
  mustChangePassword: false,
};

const accounts = new Map(
  [ana, admin].map((account) => [account.username, account]),
);

type Body = Record<string, string | undefined>;

/** Responde no lugar da API, com as mesmas mensagens e a sessão guardada em memória. */
export class FakeApi {
  account: Account | null = null;
  available = true;
  /** Executa a próxima troca de senha, mas perde a resposta. */
  dropNextResponse = false;
  /** Responde às escritas como se o admin tivesse recriado a senha. */
  resetElsewhere = false;
  password = "senha-da-ana";
  readonly writes: { path: string; body: Body | null }[] = [];

  async install(page: Page) {
    await page.route("**/api/v1/**", (route) => this.handle(route));
  }

  private async handle(route: Route) {
    const request = route.request();
    const path = new URL(request.url()).pathname.replace("/api/v1", "");
    if (!this.available) {
      await route.fulfill({ status: 502, body: "<h1>Bad Gateway</h1>" });
      return;
    }
    const body = request.postDataJSON() as Body | null;
    if (request.method() !== "GET") {
      this.writes.push({ path, body });
    }

    if (path === "/auth/login") {
      await this.login(route, body ?? {});
    } else if (!this.account) {
      await problem(route, 401, "UNAUTHENTICATED", "Entre para continuar.");
    } else if (path === "/auth/me") {
      await route.fulfill({ json: this.account });
    } else if (path === "/auth/logout") {
      this.account = null;
      await route.fulfill({ status: 204 });
    } else if (path === "/auth/password") {
      await this.changePassword(route, this.account, body ?? {});
    } else {
      await problem(route, 404, "NOT_FOUND", "Não encontrado.");
    }
  }

  private async login(route: Route, { username, password }: Body) {
    const errors: Record<string, string> = {};
    if (!username) errors.username = "Informe o usuário.";
    if (!password) errors.password = "Informe a senha.";
    if (Object.keys(errors).length > 0) {
      await invalid(route, errors);
    } else if (!accounts.has(username ?? "") || password !== this.password) {
      await problem(
        route,
        401,
        "INVALID_CREDENTIALS",
        "Usuário ou senha incorretos.",
      );
    } else {
      this.account = { ...accounts.get(username ?? "")! };
      await route.fulfill({ json: this.account });
    }
  }

  private async changePassword(
    route: Route,
    account: Account,
    { currentPassword, newPassword = "" }: Body,
  ) {
    if (this.resetElsewhere) {
      account.mustChangePassword = true;
      await problem(
        route,
        403,
        "PASSWORD_CHANGE_REQUIRED",
        "Crie a sua senha para continuar.",
      );
    } else if (newPassword.length < 8) {
      await invalid(route, { newPassword: "Use pelo menos 8 caracteres." });
    } else if (
      !account.mustChangePassword &&
      currentPassword !== this.password
    ) {
      await invalid(route, {
        currentPassword: "A senha atual está incorreta.",
      });
    } else {
      this.password = newPassword;
      account.mustChangePassword = false;
      if (this.dropNextResponse) {
        this.dropNextResponse = false;
        await route.abort();
      } else {
        await route.fulfill({ status: 204 });
      }
    }
  }
}

function invalid(route: Route, errors: Record<string, string>) {
  return problem(
    route,
    400,
    "VALIDATION_FAILED",
    "Confira os campos destacados.",
    errors,
  );
}

function problem(
  route: Route,
  status: number,
  code: string,
  detail: string,
  errors?: Record<string, string>,
) {
  return route.fulfill({
    status,
    contentType: "application/problem+json",
    body: JSON.stringify({ status, code, detail, errors }),
  });
}
