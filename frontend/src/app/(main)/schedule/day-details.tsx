"use client";

import { cn } from "cn";

import { useAccount } from "@/components/session-gate";
import { formatDay, formatMonthName, formatWeekday } from "@/lib/dates";
import type { Day, MonthDetails } from "@/lib/months";
import { joinNames, nameFinder, statusLabels } from "@/lib/schedule";

import { EditDay } from "./edit-day";

type DayDetailsProps = { month: MonthDetails; day: Day; today: string };

export function DayDetails({ month, day, today }: DayDetailsProps) {
  const { employeeId: ownEmployeeId, role } = useAccount();
  const isAdmin = role === "ADMIN";
  const nameOf = nameFinder(month, ownEmployeeId);
  const { date, holiday, onCallEmployeeId, note, assignments } = day;
  const working = assignments.filter(({ status }) => status === "WORK");
  const away = assignments.filter(({ status }) => status !== "WORK");

  return (
    <section
      aria-label="Dia escolhido"
      aria-live="polite"
      className="relative rounded-[30px] bg-primary px-6 py-6.5 text-primary-foreground"
    >
      {isAdmin && (
        <div className="notch grid h-19 w-19 place-items-end justify-items-end">
          <EditDay key={date} month={month} day={day} />
        </div>
      )}
      <p className={cn("first-letter:uppercase", isAdmin && "pr-16")}>
        {formatWeekday(date)}
        {date === today && ", hoje"}
      </p>
      <h2
        className={cn(
          "text-5xl leading-none tracking-tight font-stretch-expanded",
          isAdmin ? "mt-5" : "mt-1",
        )}
      >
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
      {note !== null && (
        <>
          <h3 className="mt-4 font-semibold">Observação</h3>
          <p className="wrap-anywhere">{note}</p>
        </>
      )}
    </section>
  );
}
