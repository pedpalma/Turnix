import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { api } from "@/lib/api";

export type NotificationType =
  | "SCHEDULE_CHANGED"
  | "MONTH_PUBLISHED"
  | "SWAP_REQUESTED"
  | "SWAP_ACCEPTED"
  | "SWAP_AWAITING_APPROVAL"
  | "SWAP_REJECTED"
  | "SWAP_APPROVED"
  | "SWAP_CANCELLED"
  | "SWAP_INVALIDATED";

export type Notification = {
  id: number;
  type: NotificationType;
  text: string;
  /** Página do site que mostra o assunto do aviso. */
  link: string;
  read: boolean;
  createdAt: string;
};

type Notifications = {
  /** Os 30 mais recentes dos últimos 90 dias, a começar pelo mais novo. */
  notifications: Notification[];
  /** Inclui os que não couberam na lista. */
  unread: number;
};

const notificationsKey = ["notifications"];

/** Confere de tempos em tempos, porque os avisos chegam pelas ações de outras pessoas. */
export function useNotifications() {
  return useQuery({
    queryKey: notificationsKey,
    queryFn: ({ signal }) => api<Notifications>("/notifications", { signal }),
    refetchInterval: 60_000,
  });
}

/** Marca como lidos os avisos até o informado; os que chegaram depois continuam por ler. */
export function useMarkRead() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (upTo: number) =>
      api("/notifications/read", { method: "POST", body: { upTo } }),
    onSettled: () => client.invalidateQueries({ queryKey: notificationsKey }),
  });
}
