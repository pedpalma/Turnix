import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { api } from "@/lib/api";

type CalendarLink = {
  /** Caminho do calendário no site; nulo enquanto a pessoa não gerou um link. */
  path: string | null;
};

const linkKey = ["calendar-link"];

export function useCalendarLink() {
  return useQuery({
    queryKey: linkKey,
    queryFn: ({ signal }) => api<CalendarLink>("/calendar/link", { signal }),
  });
}

/** Gera outro link; o anterior deixa de funcionar. */
export function useRenewCalendarLink() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: () => api<CalendarLink>("/calendar/link", { method: "POST" }),
    onSuccess: (link) => client.setQueryData(linkKey, link),
  });
}

/** Endereço completo, para colar no Google Agenda. */
export function calendarUrl(path: string) {
  return new URL(path, window.location.origin).href;
}

/** O mesmo endereço com webcal:, que abre a assinatura no calendário do aparelho. */
export function subscribeUrl(path: string) {
  return calendarUrl(path).replace(/^https?:/, "webcal:");
}
