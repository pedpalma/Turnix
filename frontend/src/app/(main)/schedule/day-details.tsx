"use client";

import { cn } from "cn";
import { ArrowLeftRight } from "lucide-react";

import { RequestSwap } from "@/components/request-swap";
import { useAccount } from "@/components/session-gate";
import { Button } from "@/components/ui/button";
import { formatDay, formatMonthName, formatWeekday } from "@/lib/dates";
import type { Day, MonthDetails } from "@/lib/months";
import {
  joinNames,
  nameFinder,
  statusLabels,
  weekdayIndex,
} from "@/lib/schedule";
import { weekdays } from "@/lib/schedule-rules";
import { useSwapOptions } from "@/lib/swaps";

import { EditDay } from "./edit-day";

type DayDetailsProps = { month: MonthDetails; day: Day; today: string };

export function DayDetails({ month, day, today }: DayDetailsProps) {
  const { employeeId: ownEmployeeId, role } = useAccount();
  const isAdmin = role === "ADMIN";
  // Só aparece nos dias que a pessoa pode oferecer em uma troca.
  const canSwap =
    useSwapOptions(null, role === "EMPLOYEE").data?.dates.includes(day.date) ??
    false;
  const hasNotch = isAdmin || canSwap;
  const nameOf = nameFinder(month, ownEmployeeId);
  const { date, holiday, onCallEmployeeId, note, assignments } = day;
  const working = assignments.filter(({ status }) => status === "WORK");
  const away = assignments.filter(({ status }) => status !== "WORK");
  // Feriado não conta como folga fixa, mesmo no dia dela. O dia fixo é o de agora: não diz o motivo das folgas passadas.
  const isFixedDayOff = (employeeId: number) => {
    const fixedDayOff = month.people.find(
      (person) => person.employeeId === employeeId,
    )?.fixedDayOff;
    return (
      date >= today &&
      holiday === null &&
      fixedDayOff !== undefined &&
      fixedDayOff !== null &&
      weekdayIndex(date) === weekdays.indexOf(fixedDayOff)
    );
  };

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
      {canSwap && (
        <div className="notch grid h-19 w-19 place-items-end justify-items-end">
          <RequestSwap
            key={date}
            date={date}
            render={
              <Button
                variant="icon"
                aria-label={`Pedir troca de ${formatDay(date)}`}
                className="size-15 text-foreground"
              />
            }
          >
            <ArrowLeftRight aria-hidden className="size-5.5" />
          </RequestSwap>
        </div>
      )}
      <p className={cn("first-letter:uppercase", hasNotch && "pr-16")}>
        {formatWeekday(date)}
        {date === today && ", hoje"}
      </p>
      <h2
        className={cn(
          "text-5xl leading-none tracking-tight font-stretch-expanded",
          hasNotch ? "mt-5" : "mt-1",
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
                status !== "OFF"
                  ? `${nameOf(employeeId)} (${statusLabels[status]})`
                  : isFixedDayOff(employeeId)
                    ? `${nameOf(employeeId)} (folga fixa)`
                    : nameOf(employeeId),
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
