"use client";

import { cn } from "cn";
import Link from "next/link";

import { Badge } from "@/components/ui/badge";
import { Panel } from "@/components/ui/panel";
import { formatMonth } from "@/lib/dates";
import { useMonth, type Month } from "@/lib/months";
import { isSpecial, statusOf, weekdayIndex } from "@/lib/schedule";

type OtherMonthsProps = {
  months: Month[];
  index: number;
  /** Pessoa com os dias especiais de trabalho marcados, se houver. */
  person: number | null;
};

/** Os dois meses mais próximos, com preferência para os seguintes. */
export function OtherMonths({ months, index, person }: OtherMonthsProps) {
  const others = [index + 1, index + 2, index - 1, index - 2]
    .filter((other) => other in months)
    .slice(0, 2)
    .sort((a, b) => a - b);
  if (others.length === 0) {
    return null;
  }
  return (
    <Panel>
      <h2>Outros meses</h2>
      <ul className="mt-3 grid gap-2.5">
        {others.map((other) => (
          <li key={months[other].month}>
            <MonthLink {...months[other]} person={person} />
          </li>
        ))}
      </ul>
      <ul className="mt-3.5 flex flex-wrap gap-x-4.5 gap-y-1.5 text-sm text-muted-foreground">
        {person !== null && (
          <li className="flex items-center gap-1.75">
            <span className="size-3 rounded-full bg-success-soft inset-ring inset-ring-success" />
            Fim de semana ou feriado de trabalho
          </li>
        )}
        <li className="flex items-center gap-1.75">
          <span className="size-3 rounded-full inset-ring-2 inset-ring-warning" />
          Feriado
        </li>
      </ul>
    </Panel>
  );
}

function MonthLink({
  month,
  status,
  person,
}: Month & { person: number | null }) {
  const { data } = useMonth(month);
  return (
    <Link
      href={`/schedule?month=${month}`}
      className="-mx-2 block rounded-2xl p-2 transition-colors hover:bg-muted"
    >
      <span className="flex items-center justify-between gap-2 font-semibold">
        <span className="inline-block first-letter:uppercase">
          {formatMonth(month)}
        </span>
        {status === "DRAFT" && <Badge tone="warning">Rascunho</Badge>}
      </span>
      {data && (
        <span
          aria-hidden
          className="mt-1.5 grid grid-cols-7 justify-items-center text-[0.8125rem] text-muted-foreground"
        >
          {data.days.map((day) => (
            <span
              key={day.date}
              style={{ gridColumnStart: weekdayIndex(day.date) + 1 }}
              className={cn(
                "grid size-7.5 place-items-center rounded-full",
                person !== null &&
                  isSpecial(day) &&
                  statusOf(day, person) === "WORK" &&
                  "bg-success-soft font-semibold text-success",
                day.holiday !== null &&
                  "font-semibold inset-ring-2 inset-ring-warning",
              )}
            >
              {Number(day.date.slice(8))}
            </span>
          ))}
        </span>
      )}
    </Link>
  );
}
