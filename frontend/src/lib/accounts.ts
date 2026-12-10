import {
  queryOptions,
  useIsMutating,
  useMutation,
  useQuery,
  useQueryClient,
} from "@tanstack/react-query";

import { notify } from "@/components/ui/toast";
import { api } from "@/lib/api";
import { refreshMonths } from "@/lib/months";
import { onCallQuery } from "@/lib/on-call";
import type { Weekday } from "@/lib/schedule-rules";
import { sessionQuery, type Account } from "@/lib/session";

/** Conta vista por um admin. */
export type ManagedAccount = Omit<Account, "employeeId"> & {
  active: boolean;
  /** Dia de folga fixa, mesmo com a folga fixa desligada. Nulo para admin. */
  fixedDayOff: Weekday | null;
};

/** A senha provisória só vem nesta resposta: depois, nem a API sabe qual é. */
export type AccountAccess = {
  account: ManagedAccount;
  provisionalPassword: string;
};

type NewAccount = {
  role: Account["role"];
  username: string;
  name?: string;
  fixedDayOff?: Weekday | null;
  /** Vazia para a API sortear uma. */
  provisionalPassword: string;
};

const accountsQuery = queryOptions({
  queryKey: ["accounts"],
  queryFn: ({ signal }) => api<ManagedAccount[]>("/accounts", { signal }),
});

const changeKey = ["accounts", "change"];

export function useAccounts() {
  return useQuery(accountsQuery);
}

export function useIsChangingAccount() {
  return useIsMutating({ mutationKey: changeKey }) > 0;
}

/**
 * Recarrega a lista mesmo com erro: a mudança pode ter sido feita sem a resposta chegar.
 * O plantão e a escala também dependem das contas.
 */
function useRefreshAccounts() {
  const client = useQueryClient();
  return () => {
    void client.invalidateQueries(onCallQuery);
    void refreshMonths(client);
    return client.invalidateQueries(accountsQuery);
  };
}

export function useCreateAccount() {
  const refresh = useRefreshAccounts();
  return useMutation({
    mutationKey: changeKey,
    mutationFn: (account: NewAccount) =>
      api<AccountAccess>("/accounts", { method: "POST", body: account }),
    // Sem esperar a lista, para a senha aparecer logo.
    onSettled: () => void refresh(),
    // A senha não fica na memória depois de mostrada.
    gcTime: 0,
  });
}

export function useResetPassword({ id }: ManagedAccount) {
  const refresh = useRefreshAccounts();
  return useMutation({
    mutationKey: changeKey,
    mutationFn: (provisionalPassword: string) =>
      api<AccountAccess>(`/accounts/${id}/password`, {
        method: "POST",
        body: { provisionalPassword },
      }),
    onSettled: () => void refresh(),
    gcTime: 0,
  });
}

export function useUpdateAccount({ id }: ManagedAccount) {
  const client = useQueryClient();
  const refresh = useRefreshAccounts();
  return useMutation({
    mutationKey: changeKey,
    mutationFn: (changes: {
      username: string;
      name?: string;
      fixedDayOff?: Weekday | null;
    }) =>
      api<ManagedAccount>(`/accounts/${id}`, { method: "PUT", body: changes }),
    onSuccess: () => {
      notify("Conta salva.");
      // A conta mudada pode ser a própria.
      void client.invalidateQueries(sessionQuery);
    },
    onSettled: refresh,
  });
}

export function useDeactivateAccount({ id }: ManagedAccount) {
  const refresh = useRefreshAccounts();
  return useMutation({
    mutationKey: changeKey,
    mutationFn: () =>
      api<ManagedAccount>(`/accounts/${id}/deactivate`, { method: "POST" }),
    onSuccess: () => notify("Conta desativada."),
    onSettled: refresh,
  });
}

export function useReactivateAccount() {
  const refresh = useRefreshAccounts();
  return useMutation({
    mutationKey: changeKey,
    mutationFn: ({ id }: ManagedAccount) =>
      api<ManagedAccount>(`/accounts/${id}/reactivate`, { method: "POST" }),
    onSuccess: () => notify("Conta reativada, com a mesma senha de antes."),
    onSettled: refresh,
  });
}
