import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { notify } from "@/components/ui/toast";
import { api } from "@/lib/api";
import { refreshMonths } from "@/lib/months";

export type Holiday = {
  date: string;
  name: string;
  source: "NATIONAL" | "MANUAL";
  removable: boolean;
};

const holidaysKey = ["holidays"];

export function useHolidays(year: number) {
  return useQuery({
    queryKey: [...holidaysKey, year],
    queryFn: ({ signal }) =>
      api<Holiday[]>(`/holidays?year=${year}`, { signal }),
  });
}

export function useAddHoliday() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (holiday: { date: string; name: string }) =>
      api<Holiday>("/holidays", { method: "POST", body: holiday }),
    onSuccess: () => notify("Feriado adicionado."),
    onSettled: () => {
      void refreshMonths(client);
      return client.invalidateQueries({ queryKey: holidaysKey });
    },
  });
}

export function useRemoveHoliday() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: ({ date }: Holiday) =>
      api(`/holidays/${date}`, { method: "DELETE" }),
    onSuccess: () => notify("Feriado removido."),
    onSettled: () => {
      void refreshMonths(client);
      return client.invalidateQueries({ queryKey: holidaysKey });
    },
  });
}
