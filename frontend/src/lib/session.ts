import {
  queryOptions,
  useMutation,
  useQuery,
  useQueryClient,
  type QueryClient,
} from "@tanstack/react-query";

import { api, ApiError } from "@/lib/api";

/** O admin muda a escala e as contas; o RH (HR) vê o mesmo que ele, sem mudar nada. */
export type Role = "ADMIN" | "EMPLOYEE" | "HR";

export type Account = {
  id: number;
  /** Pessoa da escala; nulo para admin e RH. */
  employeeId: number | null;
  username: string;
  /** Nome na escala; nulo para admin e RH, que não aparecem nela. */
  name: string | null;
  role: Role;
  mustChangePassword: boolean;
};

/** Admin e RH veem a escala toda, com os rascunhos, as contas e o histórico completo. */
export function seesEverything(role: Role) {
  return role !== "EMPLOYEE";
}

export const roleLabels: Record<Role, string> = {
  ADMIN: "Administrador",
  EMPLOYEE: "Funcionário",
  HR: "RH",
};

export function displayName({
  name,
  username,
}: Pick<Account, "name" | "username">) {
  return name ?? username;
}

async function fetchAccount(signal: AbortSignal): Promise<Account | null> {
  try {
    return await api<Account>("/auth/me", { signal });
  } catch (error) {
    if (error instanceof ApiError && error.code === "UNAUTHENTICATED") {
      return null;
    }
    throw error;
  }
}

function discardAccountData(client: QueryClient) {
  client.removeQueries({
    predicate: ({ queryKey }) => queryKey[0] !== "session",
  });
}

/** Conta da sessão atual, ou null para quem não entrou. O cookie só é legível pela API. */
export const sessionQuery = queryOptions({
  queryKey: ["session"],
  queryFn: async ({ client, signal }) => {
    const previous = client.getQueryData<Account | null>(["session"]);
    const account = await fetchAccount(signal);
    // Outra aba pode ter trocado a conta, porque o cookie é o mesmo.
    if (previous && previous.id !== account?.id) {
      discardAccountData(client);
    }
    return account;
  },
  refetchOnWindowFocus: "always",
});

export function useSession() {
  return useQuery(sessionQuery);
}

/** Troca a conta da sessão e descarta os dados carregados pela anterior. */
async function replaceSession(client: QueryClient, account: Account | null) {
  // Uma consulta iniciada antes responderia com a sessão antiga.
  await client.cancelQueries();
  discardAccountData(client);
  client.setQueryData(sessionQuery.queryKey, account);
}

/** A sessão terminou por uma ação da própria conta, como restaurar um backup. */
export function forgetSession(client: QueryClient) {
  return replaceSession(client, null);
}

/** Qualquer resposta da API pode revelar que a sessão acabou, mudou de conta ou teve a senha recriada. */
export function handleSessionError(client: QueryClient, error: Error) {
  if (!(error instanceof ApiError)) {
    return;
  }
  if (error.code === "UNAUTHENTICATED") {
    void replaceSession(client, null);
  } else if (
    error.code === "PASSWORD_CHANGE_REQUIRED" ||
    error.code === "FORBIDDEN"
  ) {
    void client.invalidateQueries(sessionQuery);
  }
}

export function useLogin() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (credentials: { username: string; password: string }) =>
      api<Account>("/auth/login", { method: "POST", body: credentials }),
    onSuccess: (account) => replaceSession(client, account),
  });
}

export function useLogout() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: () => api("/auth/logout", { method: "POST" }),
    onSuccess: () => replaceSession(client, null),
  });
}

export function useChangePassword() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (passwords: {
      currentPassword?: string;
      newPassword: string;
    }) => api("/auth/password", { method: "PUT", body: passwords }),
    onSuccess: async () => {
      await client.cancelQueries(sessionQuery);
      client.setQueryData(
        sessionQuery.queryKey,
        (account) => account && { ...account, mustChangePassword: false },
      );
    },
    // A senha pode ter sido trocada sem a resposta chegar, ou em outra aba.
    onError: () => void client.invalidateQueries(sessionQuery),
  });
}
