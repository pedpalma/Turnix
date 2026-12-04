import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { notify } from "@/components/ui/toast";
import { api } from "@/lib/api";
import { formatMonth } from "@/lib/dates";

export type Month = {
  /** "2030-01" */
  month: string;
  status: "DRAFT" | "PUBLISHED";
};

type Months = {
  /** Em ordem. Funcionários só recebem os publicados. */
  months: Month[];
  /** Meses que um admin pode criar agora. */
  creatable: string[];
};

const monthsKey = ["months"];

export function useMonths() {
  return useQuery({
    queryKey: monthsKey,
    queryFn: ({ signal }) => api<Months>("/months", { signal }),
  });
}

export function useCreateMonth() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (month: string) =>
      api<Month>("/months", { method: "POST", body: { month } }),
    onSuccess: ({ month }) =>
      notify(`Rascunho de ${formatMonth(month)} criado.`),
    onSettled: () => client.invalidateQueries({ queryKey: monthsKey }),
  });
}

export function usePublishMonth() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (month: string) =>
      api<Month>(`/months/${month}/publish`, { method: "POST" }),
    onSuccess: ({ month }) =>
      notify(`Escala de ${formatMonth(month)} publicada.`),
    onSettled: () => client.invalidateQueries({ queryKey: monthsKey }),
  });
}
