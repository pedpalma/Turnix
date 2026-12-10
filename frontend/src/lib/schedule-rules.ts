import {
  queryOptions,
  useMutation,
  useQuery,
  useQueryClient,
} from "@tanstack/react-query";

import { notify } from "@/components/ui/toast";
import { api } from "@/lib/api";
import { refreshMonths } from "@/lib/months";

/** Dias que podem ser de folga fixa. */
export type Weekday =
  "MONDAY" | "TUESDAY" | "WEDNESDAY" | "THURSDAY" | "FRIDAY";

export const weekdayNames: Record<Weekday, string> = {
  MONDAY: "segunda-feira",
  TUESDAY: "terça-feira",
  WEDNESDAY: "quarta-feira",
  THURSDAY: "quinta-feira",
  FRIDAY: "sexta-feira",
};

/** Na ordem da semana, de 0, na segunda-feira, a 4, na sexta. */
export const weekdays = Object.keys(weekdayNames) as Weekday[];

type ScheduleRules = {
  /** Se o dia de folga fixa de cada pessoa entra na escala. */
  fixedDaysOff: boolean;
};

const rulesQuery = queryOptions({
  queryKey: ["schedule-rules"],
  queryFn: ({ signal }) => api<ScheduleRules>("/schedule-rules", { signal }),
});

export function useScheduleRules() {
  return useQuery(rulesQuery);
}

export function useChangeScheduleRules() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (rules: ScheduleRules) =>
      api<ScheduleRules>("/schedule-rules", { method: "PUT", body: rules }),
    onSuccess: (rules) => {
      client.setQueryData(rulesQuery.queryKey, rules);
      notify(
        rules.fixedDaysOff ? "Folga fixa ligada." : "Folga fixa desligada.",
      );
    },
    // A mudança pode ter sido feita sem a resposta chegar, e os rascunhos mudam com ela.
    onSettled: () => {
      void client.invalidateQueries(rulesQuery);
      void refreshMonths(client);
    },
  });
}
