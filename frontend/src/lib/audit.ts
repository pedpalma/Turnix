import { useInfiniteQuery } from "@tanstack/react-query";

import { api } from "@/lib/api";
import { formatMonth } from "@/lib/dates";

export const auditTypes = [
  "LOGIN_SUCCEEDED",
  "LOGIN_FAILED",
  "LOGIN_BLOCKED",
  "LOGOUT",
  "PASSWORD_CHANGED",
  "PASSWORD_BLOCKED",
  "BACKUP_DOWNLOADED",
  "BACKUP_VERIFIED",
  "BACKUP_RESTORED",
  "BACKUP_RESTORE_FAILED",
  "CALENDAR_LINK_CREATED",
  "CALENDAR_LINK_REPLACED",
  "SPREADSHEET_EXPORTED",
  "ACCESS_DENIED",
] as const;

export type AuditType = (typeof auditTypes)[number];

export const auditTypeLabels: Record<AuditType, string> = {
  LOGIN_SUCCEEDED: "Entrada",
  LOGIN_FAILED: "Login errado",
  LOGIN_BLOCKED: "Login bloqueado",
  LOGOUT: "Saída",
  PASSWORD_CHANGED: "Troca da própria senha",
  PASSWORD_BLOCKED: "Senha bloqueada",
  BACKUP_DOWNLOADED: "Backup baixado",
  BACKUP_VERIFIED: "Backup conferido",
  BACKUP_RESTORED: "Backup restaurado",
  BACKUP_RESTORE_FAILED: "Restauração recusada",
  CALENDAR_LINK_CREATED: "Link do calendário criado",
  CALENDAR_LINK_REPLACED: "Link do calendário trocado",
  SPREADSHEET_EXPORTED: "Planilha exportada",
  ACCESS_DENIED: "Acesso negado",
};

export type AuditEntry = {
  id: number;
  createdAt: string;
  type: AuditType;
  /** A conta envolvida, com o nome de agora; nula se não houver. */
  account: { id: number; name: string } | null;
  /** O usuário no momento, ou o digitado no login errado; nulo se o digitado não parecia um usuário. */
  username: string | null;
  detail: string | null;
  ip: string | null;
  userAgent: string | null;
};

type AuditPage = { entries: AuditEntry[]; hasMore: boolean };

export type AuditFilters = {
  account: number | null;
  type: AuditType | null;
  /** Dias, no formato 2026-12-17, incluídos. */
  from: string;
  to: string;
};

export function useAudit(filters: AuditFilters) {
  const query = new URLSearchParams();
  if (filters.account !== null) {
    query.set("account", String(filters.account));
  }
  if (filters.type) {
    query.set("type", filters.type);
  }
  if (filters.from) {
    query.set("from", filters.from);
  }
  if (filters.to) {
    query.set("to", filters.to);
  }
  return useInfiniteQuery({
    queryKey: ["audit", filters],
    queryFn: ({ pageParam, signal }) =>
      api<AuditPage>(`/audit?page=${pageParam}&${query}`, { signal }),
    initialPageParam: 1,
    getNextPageParam: ({ hasMore }, _pages, page) =>
      hasMore ? page + 1 : undefined,
    select: ({ pages }) => ({
      // Um registro novo entre duas páginas empurra os outros, e o último da anterior vem de novo.
      entries: [
        ...new Map(
          pages.flatMap(({ entries }) =>
            entries.map((entry) => [entry.id, entry] as const),
          ),
        ).values(),
      ],
      pageCount: pages.length,
    }),
    staleTime: 0,
  });
}

const reasons: Record<string, string> = {
  PASSWORD: "senha incorreta",
  BACKUP_INVALID: "arquivo inválido ou alterado",
  BACKUP_VERSION: "de outra versão do sistema",
  BACKUP_TOO_LARGE: "arquivo grande demais",
  FILE_TOO_LARGE: "arquivo grande demais",
  TOO_MANY_ATTEMPTS: "muitas tentativas",
  RESTORE_FAILED: "erro ao restaurar",
};

/** O que o registro diz além do tipo, ou null. */
export function auditDetail({ type, detail }: AuditEntry) {
  switch (type) {
    case "BACKUP_VERIFIED":
      return detail === "VALID"
        ? "Arquivo válido"
        : `Recusado: ${detail ? (reasons[detail] ?? detail) : "motivo desconhecido"}`;
    case "BACKUP_RESTORE_FAILED":
      return detail ? (reasons[detail] ?? detail) : null;
    case "SPREADSHEET_EXPORTED":
      return detail && /^\d{4}-\d{2}$/.test(detail)
        ? `Escala de ${formatMonth(detail)}`
        : detail;
    case "ACCESS_DENIED":
      return detail;
    default:
      return null;
  }
}

const browsers: [RegExp, string][] = [
  [/Edg(A|iOS)?\//, "Edge"],
  [/OPR\/|Opera/, "Opera"],
  [/SamsungBrowser\//, "Samsung Internet"],
  [/Firefox\/|FxiOS\//, "Firefox"],
  [/Chrome\/|CriOS\//, "Chrome"],
  [/Version\/[\d.]+.*Safari\//, "Safari"],
];

const systems: [RegExp, string][] = [
  [/iPhone/, "iPhone"],
  [/iPad/, "iPad"],
  [/Android/, "Android"],
  [/Windows/, "Windows"],
  [/Mac OS X|Macintosh/, "macOS"],
  [/CrOS/, "ChromeOS"],
  [/Linux/, "Linux"],
];

/** "Firefox no Windows", a partir do User-Agent. O que não for reconhecido aparece como veio. */
export function describeBrowser(userAgent: string | null) {
  if (!userAgent) {
    return "Navegador não informado";
  }
  const browser = browsers.find(([pattern]) => pattern.test(userAgent))?.[1];
  const system = systems.find(([pattern]) => pattern.test(userAgent))?.[1];
  if (browser && system) {
    return `${browser} no ${system}`;
  }
  return browser ?? system ?? userAgent;
}
