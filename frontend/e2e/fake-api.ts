import type { Page, Route } from "@playwright/test";

export type Account = {
  id: number;
  /** Igual ao id da conta, para simplificar. */
  employeeId: number | null;
  username: string;
  name: string | null;
  role: "ADMIN" | "EMPLOYEE" | "HR";
  mustChangePassword: boolean;
};

export type Weekday =
  "MONDAY" | "TUESDAY" | "WEDNESDAY" | "THURSDAY" | "FRIDAY";

const weekdays: Weekday[] = [
  "MONDAY",
  "TUESDAY",
  "WEDNESDAY",
  "THURSDAY",
  "FRIDAY",
];

export type ManagedAccount = Omit<Account, "employeeId"> & {
  active: boolean;
  /** Nulo se faltar. */
  fixedDayOff?: Weekday | null;
};

export const ana: Account = {
  id: 2,
  employeeId: 2,
  username: "ana.souza",
  name: "Ana",
  role: "EMPLOYEE",
  mustChangePassword: false,
};

export const admin: Account = {
  id: 1,
  employeeId: null,
  username: "admin",
  name: null,
  role: "ADMIN",
  mustChangePassword: false,
};

export const hr: Account = {
  id: 9,
  employeeId: null,
  username: "rh.lopes",
  name: null,
  role: "HR",
  mustChangePassword: false,
};

const accounts = new Map(
  [ana, admin, hr].map((account) => [account.username, account]),
);

/** Conteúdo do backup que a API simulada gera e aceita. */
export const backupFile = "-- backup de teste\n";

export const drawnPassword = "k7mp-x3qd-9vhr";

export type Holiday = {
  date: string;
  name: string;
  source: "NATIONAL" | "MANUAL";
  removable: boolean;
};

export type AssignmentStatus = "WORK" | "OFF" | "VACATION" | "ABSENCE";

export type ChangeEntry = {
  id: number;
  createdAt: string;
  author: { id: number; name: string } | null;
  action: string;
  target: string | null;
  items: {
    field: string;
    person: string | null;
    firstDate: string | null;
    lastDate: string | null;
    oldValue: string | null;
    newValue: string | null;
  }[];
};

export type AuditEntry = {
  id: number;
  createdAt: string;
  type: string;
  account: { id: number; name: string } | null;
  username: string | null;
  detail: string | null;
  ip: string | null;
  userAgent: string | null;
};

export type Notification = {
  id: number;
  type: string;
  text: string;
  link: string;
  read: boolean;
  createdAt: string;
};

export type Swap = {
  id: number;
  status:
    | "PENDING_COLLEAGUE"
    | "PENDING_ADMIN"
    | "APPROVED"
    | "REJECTED_BY_COLLEAGUE"
    | "REJECTED_BY_ADMIN"
    | "CANCELLED"
    | "INVALIDATED";
  requester: { employeeId: number; name: string };
  colleague: { employeeId: number; name: string };
  requesterDate: string;
  colleagueDate: string;
  createdAt: string;
  answeredAt: string | null;
  decidedAt: string | null;
  actions: ("ACCEPT" | "REJECT" | "APPROVE" | "CANCEL")[];
};

export type ColleagueOption = {
  employeeId: number;
  name: string;
  dates: string[];
};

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
  /** Segura as respostas às escritas até a promessa terminar. */
  writeDelay: Promise<void> | null = null;
  managed: ManagedAccount[] = [
    { ...admin, active: true, fixedDayOff: null },
    { ...ana, active: true, fixedDayOff: null },
  ];
  /** Se a folga fixa está ligada. */
  fixedDaysOff = false;
  /** Contas de funcionário no plantão, a começar por quem fica na próxima semana. */
  onCall: number[] = [];
  /** Segunda-feira em que as mudanças do plantão passam a valer. */
  nextMonday = "2026-12-21";
  holidays: Holiday[] = [
    {
      date: "2026-12-25",
      name: "Natal",
      source: "NATIONAL",
      removable: false,
    },
    {
      date: "2027-01-01",
      name: "Ano Novo",
      source: "NATIONAL",
      removable: false,
    },
  ];
  months: { month: string; status: "DRAFT" | "PUBLISHED" }[] = [];
  creatable = ["2026-12", "2027-01"];
  /** Situações diferentes do padrão, por data e funcionário. Nulo para quem não faz parte da equipe no dia. */
  assignments: Record<string, Record<number, AssignmentStatus | null>> = {};
  /** Funcionário de plantão, por segunda-feira. */
  onCallWeeks: Record<string, number> = {};
  /** Funcionário de plantão em dias diferentes do resto da semana. */
  onCallDays: Record<string, number | null> = {};
  notes: Record<string, string> = {};
  versions: Record<string, number> = {};
  /** Histórico que a conta atual pode ver, do mais recente para o mais antigo. */
  changes: ChangeEntry[] = [];
  /** Do mais recente para o mais antigo. */
  audit: AuditEntry[] = [];
  /** Os filtros de cada consulta à auditoria, como vieram no endereço. */
  auditQueries: string[] = [];
  /** Trocas que a conta atual vê, já com as ações dela. */
  swaps: Swap[] = [];
  /** O que veio depois do "?" em cada consulta de trocas. */
  swapQueries: string[] = [];
  /** Dias que a conta pode oferecer e, por dia, os colegas e os dias deles. */
  swapOptions: {
    dates: string[];
    colleagues: Record<string, ColleagueOption[]>;
  } = { dates: [], colleagues: {} };
  /** Erro da próxima escrita nas trocas. */
  swapError: { status: number; code: string; detail: string } | null = null;
  /** Contagem de cada mês, por pessoa. */
  counts: Record<
    string,
    {
      employeeId: number;
      name: string;
      weekends: number;
      holidays: number;
      doubleOffs: number;
    }[]
  > = {};
  /** Caminho do calendário da conta atual; nulo enquanto ela não gerou um link. */
  calendarPath: string | null = null;
  private calendarTokens = 0;
  /** Avisos da conta atual, do mais novo para o mais antigo. */
  notifications: Notification[] = [];
  /** Resposta do Início. */
  dashboard: Record<string, unknown> = {
    today: "2026-12-17",
    people: [],
    days: [],
    onCall: null,
    nextSpecialDays: [],
    nextOff: null,
    ownOnCallFrom: null,
    holidays: [],
    warnings: [],
  };
  readonly writes: { path: string; body: Body | null }[] = [];
  /** Se o próximo arquivo enviado passa na conferência. */
  backupValid = true;
  /** Erros por campo das próximas restaurações, em ordem. */
  restoreErrors: Record<string, string>[] = [];
  /** Corpo dos formulários enviados ao backup. No WebKit, vem sem o conteúdo do arquivo. */
  readonly backupForms: (string | null)[] = [];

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
    const isForm = (request.headers()["content-type"] ?? "").startsWith(
      "multipart/form-data",
    );
    const body = isForm ? null : (request.postDataJSON() as Body | null);
    if (request.method() !== "GET") {
      this.writes.push({ path, body });
      await this.writeDelay;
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
    } else if (path === "/dashboard" && !this.account.mustChangePassword) {
      await route.fulfill({ json: this.dashboard });
    } else if (path.startsWith("/swaps") && !this.account.mustChangePassword) {
      await this.handleSwaps(route, this.account, path, body ?? {});
    } else if (
      path.startsWith("/notifications") &&
      !this.account.mustChangePassword
    ) {
      await this.handleNotifications(route, body ?? {});
    } else if (path === "/calendar/link" && !this.account.mustChangePassword) {
      await this.handleCalendar(route);
    } else if (path === "/audit" && !this.account.mustChangePassword) {
      await this.showAudit(route, this.account);
    } else if (path === "/change-log" && !this.account.mustChangePassword) {
      await this.showChanges(route);
    } else if (
      path.startsWith("/months") &&
      request.method() === "GET" &&
      !this.account.mustChangePassword
    ) {
      await this.showMonths(route, this.account, path);
    } else if (
      /^\/(accounts|on-call|holidays|months|days|assignments|backups|schedule-rules)/.test(
        path,
      )
    ) {
      await this.manage(route, this.account, path, body ?? {});
    } else {
      await problem(route, 404, "NOT_FOUND", "Não encontrado.");
    }
  }

  private async handleCalendar(route: Route) {
    if (this.account?.role !== "EMPLOYEE") {
      await problem(route, 403, "FORBIDDEN", "Você não tem permissão.");
      return;
    }
    if (route.request().method() === "POST") {
      this.calendarTokens++;
      this.calendarPath = `/api/v1/calendar/token-${this.calendarTokens}.ics`;
    }
    await route.fulfill({ json: { path: this.calendarPath } });
  }

  private async handleNotifications(route: Route, body: Body) {
    if (route.request().method() === "POST") {
      for (const notification of this.notifications) {
        if (notification.id <= Number(body.upTo)) {
          notification.read = true;
        }
      }
      await route.fulfill({ status: 204 });
      return;
    }
    await route.fulfill({
      json: {
        notifications: this.notifications.slice(0, 30),
        unread: this.notifications.filter(({ read }) => !read).length,
      },
    });
  }

  private async handleSwaps(
    route: Route,
    current: Account,
    path: string,
    body: Body,
  ) {
    const request = route.request();
    const url = new URL(request.url());
    if (path === "/swaps/options") {
      const date = url.searchParams.get("date");
      await route.fulfill({
        json: {
          dates: this.swapOptions.dates,
          colleagues: date ? (this.swapOptions.colleagues[date] ?? []) : [],
        },
      });
      return;
    }
    if (path === "/swaps" && request.method() === "GET") {
      const open = url.searchParams.get("state") !== "closed";
      this.swapQueries.push(url.search);
      // Na ordem da lista; a página seguinte começa depois do id da última.
      const found = this.swaps.filter(
        ({ status }) => status.startsWith("PENDING") === open,
      );
      const after = url.searchParams.get("after");
      const start = after
        ? found.findIndex(({ id }) => id === Number(after)) + 1
        : 0;
      const shown = found.slice(start, start + 20);
      const hasMore = found.length > start + 20;
      await route.fulfill({
        json: {
          swaps: shown,
          hasMore,
          next: hasMore ? String(shown.at(-1)!.id) : null,
        },
      });
      return;
    }
    const error = this.swapError;
    this.swapError = null;
    const [, , id, action] = path.split("/");
    const swap = this.swaps.find((swap) => swap.id === Number(id));
    if (error) {
      if (swap && error.code === "SWAP_INVALIDATED") {
        Object.assign(swap, { status: "INVALIDATED", actions: [] });
      }
      await problem(route, error.status, error.code, error.detail);
    } else if (path === "/swaps") {
      const colleague = (
        this.swapOptions.colleagues[body.requesterDate ?? ""] ?? []
      ).find(({ employeeId }) => employeeId === Number(body.colleagueId));
      const created: Swap = {
        id: Math.max(0, ...this.swaps.map((swap) => swap.id)) + 1,
        status: "PENDING_COLLEAGUE",
        requester: { employeeId: current.employeeId!, name: current.name! },
        colleague: {
          employeeId: Number(body.colleagueId),
          name: colleague?.name ?? "?",
        },
        requesterDate: body.requesterDate!,
        colleagueDate: body.colleagueDate!,
        createdAt: "2026-12-17T15:00:00Z",
        answeredAt: null,
        decidedAt: null,
        actions: ["CANCEL"],
      };
      this.swaps.unshift(created);
      await route.fulfill({ status: 201, json: created });
    } else if (!swap) {
      await problem(route, 404, "NOT_FOUND", "Troca não encontrada.");
    } else {
      const status: Record<string, Swap["status"]> = {
        accept: "PENDING_ADMIN",
        approve: "APPROVED",
        reject:
          swap.status === "PENDING_COLLEAGUE"
            ? "REJECTED_BY_COLLEAGUE"
            : "REJECTED_BY_ADMIN",
        cancel: "CANCELLED",
      };
      Object.assign(swap, {
        status: status[action],
        actions: [],
        answeredAt: action === "accept" ? "2026-12-17T15:00:00Z" : null,
      });
      await route.fulfill({ json: swap });
    }
  }

  private async manage(
    route: Route,
    current: Account,
    path: string,
    body: Body,
  ) {
    if (current.mustChangePassword) {
      await problem(
        route,
        403,
        "PASSWORD_CHANGE_REQUIRED",
        "Crie a sua senha para continuar.",
      );
      return;
    }
    // O RH consulta o mesmo que o admin, menos o backup, e não muda nada.
    const canRead =
      current.role === "HR" &&
      route.request().method() === "GET" &&
      !path.startsWith("/backups");
    if (current.role !== "ADMIN" && !canRead) {
      await problem(route, 403, "FORBIDDEN", "Você não tem permissão.");
      return;
    }
    if (path.startsWith("/on-call")) {
      await this.manageOnCall(route, body);
    } else if (path.startsWith("/months")) {
      await this.manageMonths(route, path, body);
    } else if (path.startsWith("/days")) {
      await this.changeDay(route, path.split("/")[2], body);
    } else if (path === "/assignments") {
      await this.changeSpecialDays(route, body);
    } else if (path === "/assignments/period") {
      await this.changePeriod(route, body);
    } else if (path.startsWith("/holidays")) {
      await this.manageHolidays(route, path, body);
    } else if (path.startsWith("/backups")) {
      await this.manageBackups(route, path);
    } else if (path === "/schedule-rules") {
      if (route.request().method() === "PUT") {
        this.fixedDaysOff = Boolean(body.fixedDaysOff);
      }
      await route.fulfill({ json: { fixedDaysOff: this.fixedDaysOff } });
    } else {
      await this.manageAccounts(route, current, path, body);
    }
  }

  private async manageBackups(route: Route, path: string) {
    if (path === "/backups") {
      await route.fulfill({
        contentType: "application/sql;charset=UTF-8",
        headers: {
          "Content-Disposition":
            'attachment; filename="escala-backup-2026-12-17-1200.sql"',
        },
        body: backupFile,
      });
      return;
    }
    this.backupForms.push(route.request().postData());
    const errors = path === "/backups/restore" && this.restoreErrors.shift();
    if (!this.backupValid) {
      await problem(
        route,
        400,
        "BACKUP_INVALID",
        "Este arquivo não é um backup válido ou foi alterado. Nada mudou no sistema.",
      );
    } else if (path === "/backups/verify") {
      await route.fulfill({
        json: {
          createdAt: "2026-12-17T15:00:00Z",
          accounts: 3,
          months: 1,
          changes: 12,
        },
      });
    } else if (errors) {
      await invalid(route, errors);
    } else {
      this.account = null;
      await route.fulfill({ status: 204 });
    }
  }

  private async manageOnCall(route: Route, body: Body) {
    if (route.request().method() === "PUT") {
      if (String(body.seenEmployeeIds) !== String(this.onCall)) {
        await problem(
          route,
          409,
          "ROTATION_CHANGED",
          "A ordem do plantão mudou enquanto a tela estava aberta. Confira e tente de novo.",
        );
        return;
      }
      this.onCall = body.employeeIds as unknown as number[];
    }
    const team = this.managed.filter(
      ({ role, active }) => role === "EMPLOYEE" && active,
    );
    await route.fulfill({
      json: {
        changesFrom: this.nextMonday,
        turns: this.onCall.map((id, index) => {
          const week = new Date(`${this.nextMonday}T00:00:00Z`);
          week.setUTCDate(week.getUTCDate() + index * 7);
          return {
            employeeId: id,
            name: this.managed.find((item) => item.id === id)?.name,
            nextWeek: week.toISOString().slice(0, 10),
          };
        }),
        available: team
          .filter(({ id }) => !this.onCall.includes(id))
          .map(({ id, name }) => ({ employeeId: id, name })),
      },
    });
  }

  private async showMonths(route: Route, current: Account, path: string) {
    const isAdmin = current.role === "ADMIN";
    const visible = this.months.filter(
      ({ status }) => current.role !== "EMPLOYEE" || status === "PUBLISHED",
    );
    if (path === "/months") {
      await route.fulfill({
        json: { months: visible, creatable: isAdmin ? this.creatable : [] },
      });
      return;
    }
    const counted = visible.find(
      (item) => path === `/months/${item.month}/count`,
    );
    if (counted) {
      await route.fulfill({
        json: {
          month: counted.month,
          people: this.counts[counted.month] ?? [],
        },
      });
      return;
    }
    const month = visible.find((item) => path === `/months/${item.month}`);
    if (!month) {
      await problem(route, 404, "NOT_FOUND", "Mês não encontrado.");
      return;
    }
    const team = this.managed
      .filter(({ role, active }) => role === "EMPLOYEE" && active)
      .sort((a, b) => a.name!.localeCompare(b.name!));
    const days = [];
    const date = new Date(`${month.month}-01T00:00:00Z`);
    while (date.toISOString().startsWith(month.month)) {
      const iso = date.toISOString().slice(0, 10);
      const monday = new Date(date);
      monday.setUTCDate(date.getUTCDate() - ((date.getUTCDay() + 6) % 7));
      const holiday = this.holidays.find((item) => item.date === iso)?.name;
      const weekday = weekdays[(date.getUTCDay() + 6) % 7];
      days.push({
        date: iso,
        holiday: holiday ?? null,
        onCallEmployeeId:
          iso in this.onCallDays
            ? this.onCallDays[iso]
            : (this.onCallWeeks[monday.toISOString().slice(0, 10)] ?? null),
        note: this.notes[iso] ?? null,
        version: this.versions[iso] ?? 0,
        assignments: team
          .map(({ id, fixedDayOff }) => {
            const status = this.assignments[iso]?.[id];
            const isOff =
              holiday ||
              weekday === undefined ||
              (this.fixedDaysOff && fixedDayOff === weekday);
            return {
              employeeId: id,
              status: status === undefined ? (isOff ? "OFF" : "WORK") : status,
            };
          })
          .filter(({ status }) => status !== null),
      });
      date.setUTCDate(date.getUTCDate() + 1);
    }
    await route.fulfill({
      json: {
        ...month,
        people: team.map(({ id, name, fixedDayOff }) => ({
          employeeId: id,
          name,
          fixedDayOff: (this.fixedDaysOff && fixedDayOff) || null,
        })),
        days,
      },
    });
  }

  private async showChanges(route: Route) {
    const pageSize = 20;
    const query = new URL(route.request().url()).searchParams;
    const account = query.get("account");
    const end = Number(query.get("page")) * pageSize;
    const found = this.changes.filter(
      ({ author }) => !account || author?.id === Number(account),
    );
    const authors = new Map(
      this.changes.flatMap(({ author }) =>
        author ? [[author.id, author] as const] : [],
      ),
    );
    await route.fulfill({
      json: {
        entries: found.slice(end - pageSize, end),
        hasMore: found.length > end,
        authors: [...authors.values()],
      },
    });
  }

  private async showAudit(route: Route, current: Account) {
    if (current.role === "EMPLOYEE") {
      await problem(route, 403, "FORBIDDEN", "Você não tem permissão.");
      return;
    }
    const pageSize = 50;
    const query = new URL(route.request().url()).searchParams;
    const page = Number(query.get("page"));
    query.delete("page");
    this.auditQueries.push(query.toString());
    const account = query.get("account");
    const type = query.get("type");
    const from = query.get("from");
    const to = query.get("to");
    const found = this.audit.filter(
      (entry) =>
        (!account || entry.account?.id === Number(account)) &&
        (!type || entry.type === type) &&
        (!from || entry.createdAt.slice(0, 10) >= from) &&
        (!to || entry.createdAt.slice(0, 10) <= to),
    );
    const end = page * pageSize;
    await route.fulfill({
      json: {
        entries: found.slice(end - pageSize, end),
        hasMore: found.length > end,
      },
    });
  }

  private async manageMonths(route: Route, path: string, body: Body) {
    const [, , id] = path.split("/");
    if (id) {
      const month = this.months.find((item) => item.month === id);
      if (!month) {
        await problem(route, 404, "NOT_FOUND", "Mês não encontrado.");
        return;
      }
      month.status = "PUBLISHED";
      await route.fulfill({ json: month });
    } else if (!this.creatable.includes(body.month ?? "")) {
      await problem(
        route,
        409,
        "MONTH_OUT_OF_ORDER",
        "Os meses são criados em ordem. Confira a lista e tente de novo.",
      );
    } else {
      const created = { month: body.month!, status: "DRAFT" as const };
      this.months.push(created);
      const next = new Date(`${created.month}-01T00:00:00Z`);
      next.setUTCMonth(next.getUTCMonth() + 1);
      this.creatable = [next.toISOString().slice(0, 7)];
      await route.fulfill({ status: 201, json: created });
    }
  }

  private async changeDay(route: Route, date: string, body: Body) {
    const day = body as unknown as {
      version: number;
      assignments: { employeeId: number; status: AssignmentStatus }[];
      onCallEmployeeId: number | null;
      note: string;
    };
    const version = this.versions[date] ?? 0;
    if (day.version !== version) {
      await problem(
        route,
        409,
        "DAY_CHANGED",
        "Este dia mudou enquanto a tela estava aberta. Confira como ele está agora e tente de novo.",
      );
      return;
    }
    this.versions[date] = version + 1;
    this.assignments[date] = Object.fromEntries(
      day.assignments.map(({ employeeId, status }) => [employeeId, status]),
    );
    this.onCallDays[date] = day.onCallEmployeeId;
    if (day.note) {
      this.notes[date] = day.note;
    } else {
      delete this.notes[date];
    }
    await route.fulfill({ status: 204 });
  }

  private async changeSpecialDays(route: Route, body: Body) {
    const days = body.days as unknown as {
      date: string;
      version: number;
      assignments: { employeeId: number; status: AssignmentStatus }[];
    }[];
    if (days.some((day) => day.version !== (this.versions[day.date] ?? 0))) {
      await problem(
        route,
        409,
        "DAY_CHANGED",
        "A escala mudou enquanto a tela estava aberta. Confira como ela está agora e tente de novo.",
      );
      return;
    }
    for (const { date, version, assignments } of days) {
      this.versions[date] = version + 1;
      for (const { employeeId, status } of assignments) {
        (this.assignments[date] ??= {})[employeeId] = status;
      }
    }
    await route.fulfill({ status: 204 });
  }

  private async changePeriod(route: Route, body: Body) {
    const { employeeId, status, firstDate, lastDate } = body;
    const errors: Record<string, string> = {};
    if (!firstDate) errors.firstDate = "Informe a data.";
    if (!lastDate) errors.lastDate = "Informe a data.";
    if (firstDate && lastDate && lastDate < firstDate) {
      errors.lastDate = "A data final vem antes da inicial.";
    }
    if (Object.keys(errors).length > 0) {
      await invalid(route, errors);
      return;
    }
    const date = new Date(`${firstDate}T00:00:00Z`);
    while (date.toISOString().slice(0, 10) <= lastDate!) {
      const month = date.toISOString().slice(0, 7);
      if (!this.months.some((item) => item.month === month)) {
        this.months.push({ month, status: "DRAFT" });
      }
      const day = (this.assignments[date.toISOString().slice(0, 10)] ??= {});
      if (status === "STANDARD") {
        delete day[Number(employeeId)];
      } else {
        day[Number(employeeId)] = status as AssignmentStatus;
      }
      date.setUTCDate(date.getUTCDate() + 1);
    }
    await route.fulfill({ status: 204 });
  }

  private async manageHolidays(route: Route, path: string, body: Body) {
    const request = route.request();
    if (request.method() === "GET") {
      const year = new URL(request.url()).searchParams.get("year") ?? "";
      await route.fulfill({
        json: this.holidays.filter(({ date }) => date.startsWith(year)),
      });
    } else if (request.method() === "DELETE") {
      const index = this.holidays.findIndex(
        ({ date }) => path === `/holidays/${date}`,
      );
      if (index < 0) {
        await problem(route, 404, "NOT_FOUND", "Feriado não encontrado.");
      } else {
        this.holidays.splice(index, 1);
        await route.fulfill({ status: 204 });
      }
    } else {
      const { name = "", date = "" } = body;
      const errors: Record<string, string> = {};
      const existing = this.holidays.find((holiday) => holiday.date === date);
      if (!name) errors.name = "Informe o nome.";
      if (!date) errors.date = "Informe a data.";
      if (existing) errors.date = `Já é feriado: ${existing.name}.`;
      if (Object.keys(errors).length > 0) {
        await invalid(route, errors);
        return;
      }
      const holiday: Holiday = {
        date,
        name,
        source: "MANUAL",
        removable: true,
      };
      this.holidays.push(holiday);
      this.holidays.sort((a, b) => a.date.localeCompare(b.date));
      await route.fulfill({ status: 201, json: holiday });
    }
  }

  private async manageAccounts(
    route: Route,
    current: Account,
    path: string,
    body: Body,
  ) {
    const [, , id, action] = path.split("/");
    const method = route.request().method();
    if (!id && method === "GET") {
      const sorted = [...this.managed].sort(
        (a, b) => Number(b.active) - Number(a.active) || a.id - b.id,
      );
      await route.fulfill({
        json: sorted.map((item) => ({
          ...item,
          fixedDayOff: item.fixedDayOff ?? null,
        })),
      });
      return;
    }

    const account = this.managed.find((item) => item.id === Number(id));
    if (id && !account) {
      await problem(route, 404, "NOT_FOUND", "Conta não encontrada.");
      return;
    }
    const { username = "", name = null, provisionalPassword } = body;
    const fixedDayOff = (body.fixedDayOff ?? null) as Weekday | null;
    if (!action) {
      const errors: Record<string, string> = {};
      if ((account?.role ?? body.role) === "EMPLOYEE" && !name) {
        errors.name = "Informe o nome.";
      }
      if (!username) {
        errors.username = "Informe o usuário.";
      } else if (
        this.managed.some(
          (item) => item !== account && item.username === username,
        )
      ) {
        errors.username = `O usuário ${username} já existe.`;
      }
      if (Object.keys(errors).length > 0) {
        await invalid(route, errors);
        return;
      }
    }
    if (
      (!account || action === "password") &&
      provisionalPassword &&
      provisionalPassword.length < 8
    ) {
      await invalid(route, {
        provisionalPassword: "Use pelo menos 8 caracteres.",
      });
      return;
    }

    if (!account) {
      const created: ManagedAccount = {
        id: this.managed.length + 1,
        username,
        name,
        role: body.role as Account["role"],
        active: true,
        mustChangePassword: true,
        fixedDayOff,
      };
      this.managed.push(created);
      await route.fulfill({
        status: 201,
        json: {
          account: created,
          provisionalPassword: provisionalPassword || drawnPassword,
        },
      });
    } else if (action === "password" && !account.active) {
      await problem(
        route,
        409,
        "ACCOUNT_INACTIVE",
        "Reative a conta antes de criar outra senha.",
      );
    } else if (action === "password") {
      account.mustChangePassword = true;
      await route.fulfill({
        json: {
          account,
          provisionalPassword: provisionalPassword || drawnPassword,
        },
      });
    } else {
      if (action === "deactivate" && this.onCall.includes(account.id)) {
        if (this.onCall.length === 1) {
          await problem(
            route,
            409,
            "LAST_ON_CALL",
            "Esta é a única pessoa no plantão. Inclua outra antes.",
          );
          return;
        }
        this.onCall = this.onCall.filter((other) => other !== account.id);
      }
      if (action) {
        account.active = action === "reactivate";
      } else {
        if (account.id === current.id) {
          current.username = username;
        }
        Object.assign(account, { username, name, fixedDayOff });
      }
      await route.fulfill({ json: account });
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
