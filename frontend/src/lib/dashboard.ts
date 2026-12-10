import { useQuery } from "@tanstack/react-query";

import { api } from "@/lib/api";
import { useToday } from "@/lib/today";
import type { AssignmentStatus, Day, Person } from "@/lib/months";

export type Warning = {
  kind: "NOBODY_WORKING" | "ON_CALL_AWAY" | "NO_WEEKDAY_OFF";
  /** De segunda a sexta, nos de folga fixa. */
  firstDate: string;
  lastDate: string;
  /** Nos de plantão e de folga fixa. */
  employeeId: number | null;
  status: "VACATION" | "ABSENCE" | null;
};

export type Dashboard = {
  today: string;
  /** Quem aparece nos dias a partir de hoje. */
  people: Person[];
  /** Hoje e os seis dias seguintes, só os que já existem para quem consulta. */
  days: Day[];
  onCall: { employeeId: number; until: string } | null;
  /** Para admin, o próximo fim de semana ou feriado; para funcionário, o próximo em que ele trabalha. */
  nextSpecialDays: Day[];
  nextOff: { date: string; status: AssignmentStatus } | null;
  ownOnCallFrom: string | null;
  holidays: { date: string; name: string; day: Day | null }[];
  /** Só para admin, dos meses publicados. */
  warnings: Warning[];
};

export function useDashboard() {
  // Com a data na chave, uma tela aberta de um dia para o outro busca de novo na virada.
  const today = useToday();
  return useQuery({
    // Dentro dos meses, para atualizar junto com qualquer mudança na escala.
    queryKey: ["months", "dashboard", today],
    enabled: today !== null,
    queryFn: ({ signal }) => api<Dashboard>("/dashboard", { signal }),
  });
}

/** Link para o dia na tela Escala, já escolhido. */
export function dayHref(date: string) {
  return `/schedule?month=${date.slice(0, 7)}&day=${date}`;
}
