"use client";

import { useRef, useState } from "react";

import { Loading, LoadError } from "@/components/loading";
import { Button } from "@/components/ui/button";
import { Field } from "@/components/ui/field";
import { FormError } from "@/components/ui/form-error";
import { Panel } from "@/components/ui/panel";
import { Select } from "@/components/ui/select";
import { useAccounts } from "@/lib/accounts";
import {
  auditDetail,
  auditTypeLabels,
  auditTypes,
  describeBrowser,
  useAudit,
  type AuditEntry,
  type AuditFilters,
  type AuditType,
} from "@/lib/audit";
import { dateOf, formatDay, formatWeekday, timeOf } from "@/lib/dates";
import { useFocusFallback } from "@/lib/focus-fallback";
import { displayName } from "@/lib/session";
import { useToday } from "@/lib/today";

const noFilters: AuditFilters = { account: null, type: null, from: "", to: "" };

/** Acessos e ações sensíveis, com filtro por pessoa, tipo e período. */
export function Audit() {
  const today = useToday();
  const [filters, setFilters] = useState(noFilters);
  const { data: accounts } = useAccounts();
  const change = (values: Partial<AuditFilters>) =>
    setFilters((current) => ({ ...current, ...values }));
  const invalidPeriod =
    filters.from !== "" && filters.to !== "" && filters.to < filters.from;

  return (
    <div className="grid gap-5">
      <Panel aria-labelledby="audit-filters-title">
        <h2 id="audit-filters-title">Auditoria</h2>
        <p className="mt-1 text-muted-foreground">
          Entradas e saídas, senhas, backups, links do calendário, planilhas e
          acessos negados, com o IP e o navegador. Cada registro é guardado por
          um ano.
        </p>
        <div className="mt-4 grid items-start gap-4 sm:grid-cols-2 xl:grid-cols-4">
          <label className="grid gap-1.5">
            <span className="font-medium">Pessoa</span>
            <Select
              value={filters.account ?? ""}
              onChange={({ target }) =>
                change({
                  account: target.value ? Number(target.value) : null,
                })
              }
            >
              <option value="">Todas as contas</option>
              {(accounts ?? []).map((account) => (
                <option key={account.id} value={account.id}>
                  {displayName(account)}
                </option>
              ))}
            </Select>
          </label>
          <label className="grid gap-1.5">
            <span className="font-medium">Tipo</span>
            <Select
              value={filters.type ?? ""}
              onChange={({ target }) =>
                change({ type: (target.value || null) as AuditType | null })
              }
            >
              <option value="">Todos os tipos</option>
              {auditTypes.map((type) => (
                <option key={type} value={type}>
                  {auditTypeLabels[type]}
                </option>
              ))}
            </Select>
          </label>
          <Field
            label="De"
            name="from"
            type="date"
            max={today ?? undefined}
            value={filters.from}
            onChange={({ target }) => change({ from: target.value })}
          />
          <Field
            label="Até"
            name="to"
            type="date"
            min={filters.from || undefined}
            max={today ?? undefined}
            value={filters.to}
            error={
              invalidPeriod
                ? "O fim do período precisa ser depois do começo."
                : undefined
            }
            onChange={({ target }) => change({ to: target.value })}
          />
        </div>
      </Panel>
      {!invalidPeriod && (
        <Entries key={JSON.stringify(filters)} filters={filters} />
      )}
    </div>
  );
}

function Entries({ filters }: { filters: AuditFilters }) {
  const today = useToday();
  const {
    data,
    error,
    errorUpdateCount,
    isFetching,
    isFetchingNextPage,
    isFetchNextPageError,
    hasNextPage,
    fetchNextPage,
    refetch,
  } = useAudit(filters);
  const endRef = useRef<HTMLParagraphElement>(null);
  const focusFallback = useFocusFallback(endRef);

  if (!data || !today) {
    return errorUpdateCount > 0 ? (
      <LoadError
        isRetrying={isFetching}
        onRetry={() => refetch({ cancelRefetch: false })}
      />
    ) : (
      <Loading />
    );
  }

  const { entries, pageCount } = data;
  return (
    <div className="grid gap-5" {...focusFallback}>
      {entries.length === 0 && (
        <Panel>
          <p>Nenhum registro encontrado.</p>
        </Panel>
      )}
      {byDay(entries).map(([date, dayEntries]) => (
        <Panel key={date} aria-labelledby={`audit-${date}`}>
          <h2 id={`audit-${date}`} className="first-letter:uppercase">
            {dayTitle(date, today)}
          </h2>
          <ul className="mt-2 divide-y">
            {dayEntries.map((entry) => (
              <Entry key={entry.id} entry={entry} />
            ))}
          </ul>
        </Panel>
      ))}
      {hasNextPage ? (
        <div className="justify-self-center text-center">
          <FormError error={isFetchNextPageError ? error : null} />
          <Button
            variant="secondary"
            className="mt-1 bg-card"
            onClick={() => {
              if (!isFetching) {
                void fetchNextPage();
              }
            }}
          >
            {isFetchingNextPage ? "Carregando…" : "Mostrar mais antigos"}
          </Button>
        </div>
      ) : (
        pageCount > 1 && (
          <p
            ref={endRef}
            tabIndex={-1}
            className="text-center text-muted-foreground"
          >
            Fim da auditoria.
          </p>
        )
      )}
    </div>
  );
}

function Entry({ entry }: { entry: AuditEntry }) {
  const { type, account, username, ip, userAgent, createdAt } = entry;
  const detail = auditDetail(entry);
  // No login errado, um texto fora do formato de usuário não é guardado: pode ser uma senha.
  const who =
    account?.name ??
    (username ? `${username} (sem conta)` : "usuário fora do formato");
  return (
    <li className="flex gap-4 py-3">
      <time
        dateTime={createdAt}
        className="w-12 shrink-0 text-muted-foreground tabular-nums"
      >
        {timeOf(createdAt)}
      </time>
      <div className="min-w-0 flex-1">
        <p className="font-semibold">
          {auditTypeLabels[type]}
          <span className="font-normal"> · {who}</span>
        </p>
        {detail && <p className="wrap-anywhere">{detail}</p>}
        <p className="wrap-anywhere text-muted-foreground">
          {ip ?? "IP não informado"} · {describeBrowser(userAgent)}
        </p>
      </div>
    </li>
  );
}

/** Os registros já vêm em ordem. */
function byDay(entries: AuditEntry[]) {
  const days = new Map<string, AuditEntry[]>();
  for (const entry of entries) {
    const date = dateOf(entry.createdAt);
    days.set(date, [...(days.get(date) ?? []), entry]);
  }
  return [...days];
}

function dayTitle(date: string, today: string) {
  if (date === today) {
    return "Hoje";
  }
  const day = `${formatWeekday(date)}, ${formatDay(date)}`;
  return date.startsWith(today.slice(0, 4))
    ? day
    : `${day} de ${date.slice(0, 4)}`;
}
