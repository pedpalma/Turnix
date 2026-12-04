"use client";

import { useAccount } from "@/components/session-gate";
import { formatDay, formatMonthName, formatWeekday } from "@/lib/dates";
import type { Day, MonthDetails } from "@/lib/months";
import { joinNames, nameFinder, statusLabels } from "@/lib/schedule";

type DayDetailsProps = { month: MonthDetails; day: Day; today: string };

export function DayDetails({ month, day, today }: DayDetailsProps) {
  const { employeeId: ownEmployeeId } = useAccount();
  const nameOf = nameFinder(month, ownEmployeeId);
  const { date, holiday, onCallEmployeeId, assignments } = day;
  const working = assignments.filter(({ status }) => status === "WORK");
  const away = assignments.filter(({ status }) => status !== "WORK");

  return (
    <section
      aria-label="Dia escolhido"
      aria-live="polite"
      className="rounded-[30px] bg-primary px-6 py-6.5 text-primary-foreground"
    >
      <p className="first-letter:uppercase">
        {formatWeekday(date)}
        {date === today && ", hoje"}
      </p>
      <h2 className="mt-1 text-5xl leading-none tracking-tight font-stretch-expanded">
        <span className="sr-only">{formatDay(date)}</span>
        <span aria-hidden>
          {Number(date.slice(8))}{" "}
          <span className="text-2xl">{formatMonthName(date)}</span>
        </span>
      </h2>
      {holiday !== null && (
        <p className="mt-2 font-semibold wrap-anywhere">{holiday}</p>
      )}

      {assignments.length === 0 ? (
        <p className="mt-5">Ninguém na escala.</p>
      ) : (
        <>
          <h3 className="mt-5 font-semibold">
            {away.length === 0
              ? "Todos trabalham"
              : working.length === 1
                ? "Trabalha"
                : "Trabalham"}
          </h3>
          <p className="wrap-anywhere">
            {joinNames(working.map(({ employeeId }) => nameOf(employeeId))) ||
              "Ninguém"}
          </p>
        </>
      )}
      {away.length > 0 && (
        <>
          <h3 className="mt-4 font-semibold">Fora</h3>
          <p className="wrap-anywhere">
            {joinNames(
              away.map(({ employeeId, status }) =>
                status === "OFF"
                  ? nameOf(employeeId)
                  : `${nameOf(employeeId)} (${statusLabels[status]})`,
              ),
            )}
          </p>
        </>
      )}
      <h3 className="mt-4 font-semibold">Plantão</h3>
      <p className="wrap-anywhere">
        {onCallEmployeeId === null ? "Ninguém" : nameOf(onCallEmployeeId)}
      </p>
    </section>
  );
}
