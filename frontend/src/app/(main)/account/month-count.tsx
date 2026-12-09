"use client";

import { useState } from "react";

import { Loading, LoadError } from "@/components/loading";
import { useAccount } from "@/components/session-gate";
import { Panel } from "@/components/ui/panel";
import { dateOf, formatMonth } from "@/lib/dates";
import { useMonthCount, useMonths } from "@/lib/months";

/** Quantos fins de semana e feriados cada um trabalhou no mês, e quantas dobradinhas teve. */
export function MonthCount() {
  const { employeeId } = useAccount();
  const months = useMonths();
  const [chosen, setChosen] = useState<string | null>(null);
  const visible = months.data?.months.map(({ month }) => month) ?? [];
  const current = dateOf(new Date()).slice(0, 7);
  // O mês atual, ou o último antes dele, ou o primeiro que existir.
  const month =
    chosen ??
    visible.findLast((month) => month <= current) ??
    visible[0] ??
    null;
  const count = useMonthCount(month);
  const failed = months.isError || count.isError;

  return (
    <Panel aria-labelledby="month-count-title">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2 id="month-count-title">
          Contagem{month && ` de ${formatMonth(month)}`}
        </h2>
        {visible.length > 1 && month && (
          <select
            aria-label="Mês da contagem"
            value={month}
            onChange={(event) => setChosen(event.target.value)}
            className="h-10 rounded-full border border-input bg-card px-3.5"
          >
            {visible.map((month) => (
              <option key={month} value={month}>
                {formatMonth(month)}
              </option>
            ))}
          </select>
        )}
      </div>
      {months.data && !month ? (
        <p className="mt-2">Nenhum mês foi publicado ainda.</p>
      ) : count.data ? (
        <>
          <div
            role="region"
            aria-label="Tabela da contagem"
            tabIndex={0}
            className="mt-3 overflow-x-auto focus-visible:-outline-offset-3"
          >
            <table className="w-full text-left tabular-nums">
              <thead className="text-sm text-muted-foreground">
                <tr>
                  <th scope="col" className="py-2 pr-3 font-medium">
                    Pessoa
                  </th>
                  <th scope="col" className="px-2 py-2 text-right font-medium">
                    Fins de semana
                  </th>
                  <th scope="col" className="px-2 py-2 text-right font-medium">
                    Feriados
                  </th>
                  <th scope="col" className="py-2 pl-2 text-right font-medium">
                    Dobradinhas
                  </th>
                </tr>
              </thead>
              <tbody>
                {count.data.people.map((person) => {
                  const isOwn = person.employeeId === employeeId;
                  return (
                    <tr
                      key={person.employeeId}
                      aria-current={isOwn ? "true" : undefined}
                      className="group border-t border-border aria-current:font-semibold"
                    >
                      <th
                        scope="row"
                        className="py-2.5 pr-3 font-normal group-aria-current:font-semibold"
                      >
                        {person.name}
                        {isOwn && <span className="sr-only"> (você)</span>}
                      </th>
                      <td className="px-2 py-2.5 text-right">
                        {person.weekends}
                      </td>
                      <td className="px-2 py-2.5 text-right">
                        {person.holidays}
                      </td>
                      <td className="py-2.5 pl-2 text-right">
                        {person.doubleOffs}
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
          <p className="mt-3 text-sm text-muted-foreground">
            Fins de semana e feriados com trabalho, e dobradinhas, a folga no
            sábado e no domingo. O fim de semana conta no mês do domingo.
          </p>
        </>
      ) : failed ? (
        <LoadError
          isRetrying={months.isFetching || count.isFetching}
          onRetry={() => {
            void months.refetch();
            void count.refetch();
          }}
        />
      ) : (
        <Loading />
      )}
    </Panel>
  );
}
