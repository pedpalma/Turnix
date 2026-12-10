import {
  queryOptions,
  useMutation,
  useQueries,
  useQuery,
  useQueryClient,
  type QueryClient,
} from "@tanstack/react-query";

import { notify } from "@/components/ui/toast";
import { api } from "@/lib/api";
import { formatMonth } from "@/lib/dates";
import type { Weekday } from "@/lib/schedule-rules";

export type Month = {
  /** "2030-01" */
  month: string;
  status: "DRAFT" | "PUBLISHED";
};

export type AssignmentStatus = "WORK" | "OFF" | "VACATION" | "ABSENCE";

export type Person = {
  employeeId: number;
  name: string;
  /** Nulo se a pessoa não tem folga fixa ou se a folga fixa está desligada. */
  fixedDayOff: Weekday | null;
};

export type Day = {
  date: string;
  holiday: string | null;
  onCallEmployeeId: number | null;
  /** Observação para toda a equipe. */
  note: string | null;
  /** Vai junto com a edição, para ela não desfazer outra mais recente. */
  version: number;
  /** Só de quem faz parte da equipe no dia, na ordem de people. */
  assignments: { employeeId: number; status: AssignmentStatus }[];
};

export type MonthDetails = Month & { people: Person[]; days: Day[] };

type Months = {
  /** Em ordem. Funcionários só recebem os publicados. */
  months: Month[];
  /** Meses que um admin pode criar agora. */
  creatable: string[];
};

const monthsKey = ["months"];

/** Para mudanças que também alteram os meses já criados, como as de feriados e contas. */
export function refreshMonths(client: QueryClient) {
  return client.invalidateQueries({ queryKey: monthsKey });
}

export function useMonths() {
  return useQuery({
    queryKey: monthsKey,
    queryFn: ({ signal }) => api<Months>("/months", { signal }),
  });
}

function monthQuery(month: string) {
  return queryOptions({
    queryKey: [...monthsKey, month],
    queryFn: ({ signal }) => api<MonthDetails>(`/months/${month}`, { signal }),
  });
}

export type PersonCount = Person & {
  /** Fins de semana com trabalho em pelo menos um dos dias. */
  weekends: number;
  /** Feriados com trabalho. */
  holidays: number;
  /** Fins de semana de folga no sábado e no domingo. */
  doubleOffs: number;
};

/** Contagem do mês, por pessoa. Um fim de semana conta no mês do domingo. */
export function useMonthCount(month: string | null) {
  return useQuery({
    queryKey: [...monthsKey, month, "count"],
    enabled: month !== null,
    queryFn: ({ signal }) =>
      api<{ month: string; people: PersonCount[] }>(`/months/${month}/count`, {
        signal,
      }),
  });
}

export function useMonth(month: string) {
  return useQuery(monthQuery(month));
}

/** Dias de vários meses, com os que já carregaram. */
export function useDaysOf(months: string[]) {
  const results = useQueries({ queries: months.map(monthQuery) });
  const missing = results.filter(({ data }) => !data);
  return {
    days: results.flatMap(({ data }) => data?.days ?? []),
    isPending: missing.length > 0,
    isError: missing.some(({ isError }) => isError),
  };
}

type DayChange = Pick<
  Day,
  "date" | "version" | "assignments" | "onCallEmployeeId"
> & { note: string };

export function useChangeDay() {
  const client = useQueryClient();
  const change = useMutation({
    mutationFn: ({ date, ...day }: DayChange) =>
      api(`/days/${date}`, { method: "PUT", body: day }),
    onSuccess: () => notify("Escala salva."),
    onSettled: () => refreshMonths(client),
  });
  /** O dia como está agora, depois de a escala ser recarregada. */
  function latest(date: string) {
    return client
      .getQueryData(monthQuery(date.slice(0, 7)).queryKey)
      ?.days.find((day) => day.date === date);
  }
  return { change, latest };
}

export function useChangeSpecialDays() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (days: Pick<Day, "date" | "version" | "assignments">[]) =>
      api("/assignments", { method: "PATCH", body: { days } }),
    onSuccess: () => notify("Escala salva."),
    onSettled: () => refreshMonths(client),
  });
}

export type PeriodStatus = "VACATION" | "ABSENCE" | "STANDARD";

const periodMessages: Record<PeriodStatus, string> = {
  VACATION: "Férias lançadas.",
  ABSENCE: "Ausência lançada.",
  STANDARD: "Dias de volta ao padrão.",
};

export function useChangePeriod() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (period: {
      employeeId: number;
      status: PeriodStatus;
      firstDate: string | null;
      lastDate: string | null;
    }) => api("/assignments/period", { method: "POST", body: period }),
    onSuccess: (_data, { status }) => notify(periodMessages[status]),
    onSettled: () => refreshMonths(client),
  });
}

export function useCreateMonth() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (month: string) =>
      api<Month>("/months", { method: "POST", body: { month } }),
    onSuccess: ({ month }) =>
      notify(`Rascunho de ${formatMonth(month)} criado.`),
    onSettled: () => refreshMonths(client),
  });
}

export function usePublishMonth() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (month: string) =>
      api<Month>(`/months/${month}/publish`, { method: "POST" }),
    onSuccess: ({ month }) =>
      notify(`Escala de ${formatMonth(month)} publicada.`),
    onSettled: () => refreshMonths(client),
  });
}
