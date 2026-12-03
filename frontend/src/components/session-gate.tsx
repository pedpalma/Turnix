"use client";

import { useRouter } from "next/navigation";
import { createContext, use, useEffect, type ReactNode } from "react";

import { Button } from "@/components/ui/button";
import { useSession, type Account } from "@/lib/session";

type Status = "signed-out" | "password-pending" | "active";

const homeByStatus: Record<Status, string> = {
  "signed-out": "/login",
  "password-pending": "/first-access",
  active: "/",
};

function statusOf(account: Account | null): Status {
  if (!account) {
    return "signed-out";
  }
  return account.mustChangePassword ? "password-pending" : "active";
}

const AccountContext = createContext<Account | null>(null);

/** Conta de quem entrou. Só existe dentro de um SessionGate que exige sessão. */
export function useAccount() {
  const account = use(AccountContext);
  if (!account) {
    throw new Error("useAccount precisa de um SessionGate que exija sessão");
  }
  return account;
}

type SessionGateProps = { allow: Status; children: ReactNode };

/**
 * Mostra o conteúdo só na situação esperada e leva as demais para a página certa.
 * Serve à navegação: quem protege os dados é a API.
 */
export function SessionGate({ allow, children }: SessionGateProps) {
  const router = useRouter();
  const { data: account, errorUpdateCount, isFetching, refetch } = useSession();
  const status = account === undefined ? undefined : statusOf(account);
  const redirectTo =
    status && status !== allow ? homeByStatus[status] : undefined;

  useEffect(() => {
    if (redirectTo) {
      router.replace(redirectTo);
    }
  }, [redirectTo, router]);

  if (account === undefined && errorUpdateCount > 0) {
    return (
      <div className="m-auto grid max-w-100 justify-items-center gap-4 p-6 text-center">
        <p role="alert">
          Não foi possível falar com o servidor. Tente de novo em instantes.
        </p>
        <Button onClick={() => refetch({ cancelRefetch: false })}>
          {isFetching ? "Tentando…" : "Tentar de novo"}
        </Button>
      </div>
    );
  }
  if (account === undefined || redirectTo) {
    return (
      <p
        role="status"
        className="m-auto animate-appear-late p-6 text-center text-muted-foreground"
      >
        Carregando…
      </p>
    );
  }
  // A chave recria a tela se a conta mudar, para nada digitado por uma passar para a outra.
  return (
    <AccountContext key={account?.username} value={account}>
      {children}
    </AccountContext>
  );
}
