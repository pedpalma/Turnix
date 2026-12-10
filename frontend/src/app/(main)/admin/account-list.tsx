"use client";

import { cn } from "cn";
import type { ReactNode } from "react";

import { Loading, LoadError } from "@/components/loading";
import { useAccount } from "@/components/session-gate";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { FormError } from "@/components/ui/form-error";
import { Panel } from "@/components/ui/panel";
import {
  useAccounts,
  useReactivateAccount,
  type ManagedAccount,
} from "@/lib/accounts";
import { displayName, roleLabels } from "@/lib/session";

import type { Step } from "./account-dialog";

type AccountListProps = { onSelect: (step: Step) => void };

/** @param action botão no topo da lista, como o de adicionar */
export function AccountList({
  onSelect,
  action,
}: AccountListProps & { action?: ReactNode }) {
  const {
    data: accounts,
    errorUpdateCount,
    isFetching,
    refetch,
  } = useAccounts();
  const reactivate = useReactivateAccount();

  if (!accounts) {
    return (
      <Panel>
        {errorUpdateCount > 0 ? (
          <LoadError
            isRetrying={isFetching}
            onRetry={() => refetch({ cancelRefetch: false })}
          />
        ) : (
          <Loading />
        )}
      </Panel>
    );
  }

  const onSchedule = accounts.filter(
    ({ active, role }) => active && role === "EMPLOYEE",
  ).length;

  return (
    <Panel>
      <div className="flex flex-wrap items-center justify-between gap-x-4 gap-y-1">
        <div className="flex flex-wrap items-baseline gap-x-3">
          <h2>Contas</h2>
          <p className="text-muted-foreground">{onSchedule} na escala</p>
        </div>
        {action}
      </div>
      <ul className="mt-2 divide-y">
        {accounts.map((account) => (
          <AccountRow
            key={account.id}
            account={account}
            isReactivating={
              reactivate.isPending && reactivate.variables.id === account.id
            }
            reactivateError={
              reactivate.variables?.id === account.id ? reactivate.error : null
            }
            onReactivate={() => {
              if (!reactivate.isPending) {
                reactivate.mutate(account);
              }
            }}
            onSelect={onSelect}
          />
        ))}
      </ul>
    </Panel>
  );
}

type AccountRowProps = AccountListProps & {
  account: ManagedAccount;
  isReactivating: boolean;
  reactivateError: Error | null;
  onReactivate: () => void;
};

function AccountRow({
  account,
  isReactivating,
  reactivateError,
  onReactivate,
  onSelect,
}: AccountRowProps) {
  const { id, username, role, active, mustChangePassword } = account;
  const viewer = useAccount();
  const isOwn = viewer.id === id;
  // O RH só consulta.
  const canEdit = viewer.role === "ADMIN";
  const name = displayName(account);
  return (
    <li className="flex flex-wrap items-center gap-x-4 gap-y-2 py-3.5">
      <span
        aria-hidden
        className={cn(
          "grid size-11 shrink-0 place-items-center rounded-full bg-muted text-sm font-semibold text-muted-foreground",
          isOwn && "bg-primary text-primary-foreground",
        )}
      >
        {[...name][0]?.toUpperCase()}
      </span>
      <div
        className={cn(
          "min-w-0 flex-1 max-md:basis-[calc(100%-60px)]",
          !active && "text-muted-foreground",
        )}
      >
        <p className="font-semibold break-words">{name}</p>
        {role === "EMPLOYEE" && (
          <p className="break-words text-muted-foreground">{username}</p>
        )}
      </div>
      <div className="flex flex-wrap gap-2 max-md:ml-15 max-md:empty:hidden">
        {role !== "EMPLOYEE" && <Badge tone="info">{roleLabels[role]}</Badge>}
        {!active && <Badge>Desativada</Badge>}
        {active && mustChangePassword && (
          <Badge tone="warning">Falta o primeiro acesso</Badge>
        )}
      </div>
      <div className="ml-auto flex gap-4.5 empty:hidden">
        {canEdit && active && !isOwn && (
          <Button
            variant="link"
            onClick={() => onSelect({ kind: "reset", account })}
          >
            Nova senha<span className="sr-only"> para {name}</span>
          </Button>
        )}
        {/* O mesmo botão nos dois casos, para o foco não se perder quando a situação muda. */}
        {canEdit && (
          <Button
            key="main"
            variant="link"
            onClick={
              active ? () => onSelect({ kind: "edit", account }) : onReactivate
            }
          >
            {active ? "Editar" : isReactivating ? "Reativando…" : "Reativar"}
            <span className="sr-only"> {name}</span>
          </Button>
        )}
      </div>
      {canEdit && !active && (
        <div className="-mt-2 basis-full">
          <FormError error={reactivateError} />
        </div>
      )}
    </li>
  );
}
