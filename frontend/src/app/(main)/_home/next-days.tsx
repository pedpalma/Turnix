"use client";

import { cn } from "cn";
import { MessageSquareText } from "lucide-react";
import Link from "next/link";

import { useAccount } from "@/components/session-gate";
import { Panel } from "@/components/ui/panel";
import { formatDay, formatShortWeekday, formatWeekday } from "@/lib/dates";
import { dayHref, type Dashboard } from "@/lib/dashboard";
import type { Day } from "@/lib/months";
import { isSpecial, joinNames, nameFinder, statusLabels } from "@/lib/schedule";

import { dotStatusOf, StatusDot } from "../schedule/status-dot";
import { shortDate } from "@/lib/texts";

/** Hoje e os seis dias seguintes, com as observações deles. */
export function NextDays({ dashboard }: { dashboard: Dashboard }) {
  const { employeeId: ownEmployeeId } = useAccount();
  const nameOf = nameFinder(dashboard, ownEmployeeId);
  const { today, days } = dashboard;
  const notes = days.filter(({ note }) => note !== null);

  return (
    <Panel aria-labelledby="next-days-title">
      <div className="flex items-baseline justify-between gap-4">
        <h2 id="next-days-title">Próximos dias</h2>
        <Link
          href="/schedule"
          className="font-semibold text-link hover:underline"
        >
          Ver o mês
        </Link>
      </div>
      {days.length === 0 ? (
        <p className="mt-3 text-muted-foreground">
          A escala desses dias ainda não está disponível.
        </p>
      ) : (
        <ul className="mt-3 grid md:grid-cols-7 md:gap-1">
          {days.map((day) => (
            <li
              key={day.date}
              className="max-md:border-t max-md:first:border-0"
            >
              <DayLink
                day={day}
                isToday={day.date === today}
                ownEmployeeId={ownEmployeeId}
                nameOf={nameOf}
              />
            </li>
          ))}
        </ul>
      )}
      {notes.length > 0 && (
        <ul className="mt-3 grid gap-2 border-t pt-3.5">
          {notes.map(({ date, note }) => (
            <li key={date} className="flex gap-2.5">
              <MessageSquareText
                aria-hidden
                className="mt-0.5 size-5 shrink-0 text-muted-foreground"
              />
              <p className="min-w-0 wrap-anywhere">
                <strong className="mr-1.5 font-semibold">
                  {date === today ? "Hoje" : shortDate(date)}
                </strong>
                {note}
              </p>
            </li>
          ))}
        </ul>
      )}
    </Panel>
  );
}

type DayLinkProps = {
  day: Day;
  isToday: boolean;
  ownEmployeeId: number | null;
  nameOf: (employeeId: number) => string;
};

function DayLink({ day, isToday, ownEmployeeId, nameOf }: DayLinkProps) {
  const { date, holiday, assignments } = day;
  const dot = dotStatusOf(day, ownEmployeeId);
  const lines = isSpecial(day)
    ? assignments
        .filter(({ status }) => status === "WORK")
        .map(({ employeeId }) => nameOf(employeeId))
    : assignments
        .filter(({ status }) => status !== "WORK")
        .map(
          ({ employeeId, status }) =>
            `${nameOf(employeeId)}: ${statusLabels[status]}`,
        );
  const empty = isSpecial(day) ? "Ninguém" : "Todos";
  const description = [
    `${formatWeekday(date)}, ${formatDay(date)}`,
    holiday,
    isSpecial(day)
      ? `Trabalham: ${joinNames(lines) || "ninguém"}`
      : lines.length
        ? `Fora: ${joinNames(lines)}`
        : "Todos trabalham",
  ]
    .filter(Boolean)
    .join(". ");

  return (
    <Link
      href={dayHref(date)}
      aria-current={isToday ? "date" : undefined}
      className={cn(
        "flex gap-3 rounded-2xl px-1 py-2.5 text-sm transition-colors hover:bg-muted max-md:items-baseline md:h-full md:flex-col md:gap-1 md:px-2.5 md:py-3",
        isSpecial(day) && "md:bg-muted/60",
      )}
    >
      <span className="sr-only">{description}</span>
      <span
        aria-hidden
        className="flex w-20 shrink-0 items-center gap-1.5 md:w-auto"
      >
        <span className="text-muted-foreground">
          {formatShortWeekday(date)}
        </span>
        <b
          className={cn(
            "grid size-8 place-items-center rounded-full text-base font-medium font-stretch-semi-expanded",
            isToday && "border-2 border-dashed border-link text-link",
          )}
        >
          {Number(date.slice(8))}
        </b>
        {dot && <StatusDot status={dot} />}
      </span>
      <span aria-hidden className="grid min-w-0 gap-0.5 leading-snug">
        {holiday !== null && (
          <span className="font-medium wrap-anywhere text-warning">
            {holiday}
          </span>
        )}
        {lines.length > 0 ? (
          lines.map((line) => (
            <span
              key={line}
              className={cn(
                "wrap-anywhere",
                (!isSpecial(day) || line === "Você") && "text-muted-foreground",
                line === "Você" && "font-semibold text-link",
              )}
            >
              {line}
            </span>
          ))
        ) : (
          <span className="text-muted-foreground">{empty}</span>
        )}
      </span>
    </Link>
  );
}
