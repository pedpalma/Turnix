import {
  useMutation,
  useQuery,
  useQueryClient,
  type QueryClient,
} from "@tanstack/react-query";

import { notify } from "@/components/ui/toast";
import { api } from "@/lib/api";
import { formatMonth } from "@/lib/dates";

export type Month = {
  /** "2030-01" */
  month: string;
  status: "DRAFT" | "PUBLISHED";
};

export type AssignmentStatus = "WORK" | "OFF" | "VACATION" | "ABSENCE";

export type Person = { employeeId: number; name: string };

export type Day = {
  date: string;
  holiday: string | null;
  onCallEmployeeId: number | null;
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

export function useMonth(month: string) {
  return useQuery({
    queryKey: [...monthsKey, month],
    queryFn: ({ signal }) => api<MonthDetails>(`/months/${month}`, { signal }),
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
