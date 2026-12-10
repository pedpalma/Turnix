import { useInfiniteQuery } from "@tanstack/react-query";

import { api } from "@/lib/api";

export type ChangeItem = {
  field:
    | "USERNAME"
    | "NAME"
    | "FIXED_DAY_OFF"
    | "FIXED_DAYS_OFF"
    | "ROTATION"
    | "MONTH"
    | "HOLIDAY"
    | "JOINED"
    | "LEFT"
    | "STATUS"
    | "ON_CALL"
    | "NOTE"
    | "BACKUP";
  /** Nome na escala, nas mudanças de situação. */
  person: string | null;
  /** A mudança vale para todos os dias entre as duas datas. Nulas no que não tem data. */
  firstDate: string | null;
  lastDate: string | null;
  /** Nulo se não havia valor. */
  oldValue: string | null;
  newValue: string | null;
};

type Author = { id: number; name: string };

export type ChangeEntry = {
  id: number;
  createdAt: string;
  /** Nulo para os comandos do servidor. */
  author: Author | null;
  action:
    | "ACCOUNT_CREATED"
    | "ACCOUNT_UPDATED"
    | "ACCOUNT_DEACTIVATED"
    | "ACCOUNT_REACTIVATED"
    | "PASSWORD_RESET"
    | "EMPLOYEE_JOINED"
    | "EMPLOYEE_LEFT"
    | "ROTATION_CHANGED"
    | "ON_CALL_CHANGED"
    | "HOLIDAY_ADDED"
    | "HOLIDAY_REMOVED"
    | "MONTH_CREATED"
    | "MONTH_PUBLISHED"
    | "DAY_CHANGED"
    | "VACATION_ADDED"
    | "ABSENCE_ADDED"
    | "STANDARD_RESTORED"
    | "SPECIAL_DAYS_CHANGED"
    | "SWAP_APPROVED"
    | "FIXED_DAYS_OFF_CHANGED"
    | "BACKUP_CREATED"
    | "BACKUP_RESTORED";
  /** Conta que foi mudada, nas ações de gestão de contas. */
  target: string | null;
  items: ChangeItem[];
};

type ChangeLogPage = {
  /** Do mais recente para o mais antigo. */
  entries: ChangeEntry[];
  hasMore: boolean;
  /** Contas com mudanças que quem consulta pode ver. */
  authors: Author[];
};

/** @param author conta que fez as mudanças, ou null para todas */
export function useChangeLog(author: number | null = null) {
  return useInfiniteQuery({
    queryKey: ["change-log", author],
    queryFn: ({ pageParam, signal }) =>
      api<ChangeLogPage>(
        `/change-log?page=${pageParam}${author === null ? "" : `&account=${author}`}`,
        { signal },
      ),
    initialPageParam: 1,
    getNextPageParam: ({ hasMore }, _pages, page) =>
      hasMore ? page + 1 : undefined,
    select: ({ pages }) => ({
      // Uma mudança feita entre duas páginas empurra as outras, e a última da anterior vem de novo.
      entries: [
        ...new Map(
          pages.flatMap(({ entries }) =>
            entries.map((entry) => [entry.id, entry] as const),
          ),
        ).values(),
      ],
      authors: pages[0].authors,
      pageCount: pages.length,
    }),
    // Quase toda mudança do sistema entra no histórico: cada visita busca de novo.
    staleTime: 0,
  });
}
