"use client";

import Link from "next/link";

import { Badge } from "@/components/ui/badge";
import { Panel } from "@/components/ui/panel";
import { formatDay, formatPeriod } from "@/lib/dates";
import { dayHref, type Dashboard, type Warning } from "@/lib/dashboard";
import { nameFinder } from "@/lib/schedule";

import { capitalize } from "@/lib/texts";

/** Avisos da escala publicada, a partir de hoje. Só para admin e RH. */
export function Attention({ dashboard }: { dashboard: Dashboard }) {
  const { today, warnings } = dashboard;
  const nameOf = nameFinder(dashboard, null);
  const titleOf = ({ kind, employeeId, status }: Warning) => {
    switch (kind) {
      case "NOBODY_WORKING":
        return "Ninguém trabalha";
      case "ON_CALL_AWAY":
        return `${nameOf(employeeId!)} de plantão ${status === "VACATION" ? "nas férias" : "durante a ausência"}`;
      case "NO_WEEKDAY_OFF":
        return `${nameOf(employeeId!)} sem folga no meio da semana`;
    }
  };

  return (
    <Panel aria-labelledby="attention-title">
      <div className="flex items-center justify-between gap-4">
        <h2 id="attention-title">Precisa de atenção</h2>
        {warnings.length > 0 && (
          <Badge tone="warning">
            <span className="sr-only">Avisos: </span>
            {warnings.length}
          </Badge>
        )}
      </div>
      {warnings.length === 0 ? (
        <p className="mt-2 text-muted-foreground">
          Nada a conferir na escala publicada.
        </p>
      ) : (
        <ul className="mt-2 divide-y">
          {warnings.map((warning) => (
            <li
              key={`${warning.kind}-${warning.firstDate}-${warning.employeeId}`}
              className="flex items-center justify-between gap-3 py-3"
            >
              <div className="grid min-w-0">
                <strong className="font-semibold wrap-anywhere">
                  {titleOf(warning)}
                </strong>
                <span className="text-sm text-muted-foreground">
                  {capitalize(
                    formatPeriod(
                      warning.firstDate,
                      warning.lastDate,
                      today.slice(0, 4),
                    ),
                  )}
                </span>
              </div>
              <Link
                href={dayHref(warning.firstDate)}
                aria-label={`Ver ${formatDay(warning.firstDate)}`}
                className="shrink-0 font-semibold text-link hover:underline"
              >
                Ver dia
              </Link>
            </li>
          ))}
        </ul>
      )}
    </Panel>
  );
}
