"use client";

import { cn } from "cn";
import { Check } from "lucide-react";
import { useEffect, useRef } from "react";

import { useAccount } from "@/components/session-gate";
import type { SpecialDaysEdits } from "@/components/special-days-edits";
import { Badge } from "@/components/ui/badge";
import { Panel } from "@/components/ui/panel";
import {
  formatDay,
  formatMonth,
  formatShortWeekday,
  formatWeekday,
  nextDay,
} from "@/lib/dates";
import type { AssignmentStatus, Day, MonthDetails } from "@/lib/months";
import { isSpecial, nameFinder, statusLabels, statusOf } from "@/lib/schedule";

type SpecialDaysProps = {
  month: MonthDetails;
  today: string;
  edits: SpecialDaysEdits;
};

/** Fins de semana e feriados do mês, com uma linha por pessoa. Só um admin muda as situações. */
export function SpecialDays({ month, today, edits }: SpecialDaysProps) {
  const { employeeId: ownEmployeeId, role } = useAccount();
  const isAdmin = role === "ADMIN";
  const nameOf = nameFinder(month, ownEmployeeId);
  const days = month.days.filter(isSpecial);
  const people = month.people.filter(({ employeeId }) =>
    days.some((day) => statusOf(day, employeeId)),
  );
  const holidays = days.filter(({ holiday }) => holiday !== null);
  // Um espaço separa os fins de semana.
  const gapOf = (index: number) =>
    index > 0 && nextDay(days[index - 1].date) !== days[index].date && "pl-4";
  const currentStatus = (day: Day, employeeId: number) =>
    edits.chosenStatus(day, employeeId) ?? statusOf(day, employeeId);

  // Em telas estreitas, a grade abre nos próximos dias, e não no começo do mês.
  const scrollRef = useRef<HTMLDivElement>(null);
  const nextIndex = days.findIndex(({ date }) => date >= today);
  useEffect(() => {
    const [corner, ...columns] =
      scrollRef.current?.querySelectorAll<HTMLElement>("thead th") ?? [];
    if (scrollRef.current && nextIndex > 0) {
      scrollRef.current.scrollLeft =
        columns[nextIndex].offsetLeft - corner.offsetWidth;
    }
  }, [nextIndex]);

  if (people.length === 0) {
    return (
      <Panel>
        <p>Ninguém na escala dos fins de semana e feriados.</p>
      </Panel>
    );
  }

  return (
    <Panel className="px-3 py-4 md:px-6.5 md:py-5">
      <div
        ref={scrollRef}
        role="region"
        aria-label={`Fins de semana e feriados de ${formatMonth(month.month)}`}
        tabIndex={0}
        className="relative overflow-x-auto focus-visible:-outline-offset-3"
      >
        <table className="w-full text-center">
          <thead>
            <tr>
              <th
                scope="col"
                className="sticky -left-px z-1 bg-card px-2 pb-3 text-left align-bottom text-sm font-normal text-muted-foreground"
              >
                Pessoa
              </th>
              {days.map(({ date, holiday }, index) => (
                <th
                  key={date}
                  scope="col"
                  aria-current={date === today ? "date" : undefined}
                  className={cn("px-0.75 pb-2 font-normal", gapOf(index))}
                >
                  <span className="sr-only">
                    {[formatWeekday(date), formatDay(date), holiday]
                      .filter(Boolean)
                      .join(", ")}
                  </span>
                  <span
                    aria-hidden
                    className={cn(
                      "block text-sm text-muted-foreground",
                      holiday !== null && "font-medium text-warning",
                    )}
                  >
                    {holiday === null ? formatShortWeekday(date) : "Feriado"}
                  </span>
                  <b
                    aria-hidden
                    className={cn(
                      "mx-auto grid size-9 place-items-center rounded-full text-lg font-medium font-stretch-semi-expanded",
                      date < today && "text-muted-foreground",
                      date === today &&
                        "border-2 border-dashed border-link text-link",
                    )}
                  >
                    {Number(date.slice(8))}
                  </b>
                </th>
              ))}
              <th
                scope="col"
                className="px-2 pb-3 pl-4 align-bottom text-sm font-normal text-muted-foreground"
              >
                Total
              </th>
            </tr>
          </thead>
          <tbody>
            {people.map(({ employeeId }) => (
              <tr key={employeeId} className="border-t">
                <th
                  scope="row"
                  className={cn(
                    "sticky -left-px z-1 max-w-24 min-w-20 bg-card px-2 py-1 text-left leading-tight font-medium wrap-anywhere md:max-w-52 md:min-w-32",
                    employeeId === ownEmployeeId && "font-semibold text-link",
                  )}
                >
                  {nameOf(employeeId)}
                </th>
                {days.map((day, index) => (
                  <td key={day.date} className={cn("p-0.75", gapOf(index))}>
                    <StatusCell
                      status={currentStatus(day, employeeId)}
                      isUnsaved={
                        edits.chosenStatus(day, employeeId) !== undefined
                      }
                      label={`${nameOf(employeeId)} trabalha em ${formatDay(day.date)}`}
                      isDisabled={edits.isSaving}
                      onToggle={
                        isAdmin
                          ? () => edits.toggle(day, employeeId)
                          : undefined
                      }
                    />
                  </td>
                ))}
                <td className="px-2 pl-4 font-semibold font-stretch-semi-expanded">
                  {
                    days.filter(
                      (day) => currentStatus(day, employeeId) === "WORK",
                    ).length
                  }
                </td>
              </tr>
            ))}
          </tbody>
          <tfoot>
            <tr className="border-t">
              <th
                scope="row"
                className="sticky -left-px z-1 bg-card px-2 py-2.5 text-left text-sm leading-tight font-normal text-muted-foreground"
              >
                Trabalham
              </th>
              {days.map((day, index) => {
                const working = people.filter(
                  ({ employeeId }) => currentStatus(day, employeeId) === "WORK",
                ).length;
                return (
                  <td
                    key={day.date}
                    className={cn("px-0.75 py-2.5", gapOf(index))}
                  >
                    <span
                      className={cn(
                        "mx-auto grid size-7.5 place-items-center rounded-full",
                        working === 0 &&
                          "bg-warning-soft font-bold text-warning",
                      )}
                    >
                      {working}
                    </span>
                  </td>
                );
              })}
              <td />
            </tr>
          </tfoot>
        </table>
      </div>
      <div className="grid gap-2 border-t px-2 pt-3.5 text-sm text-muted-foreground">
        <ul className="flex flex-wrap gap-x-4.5 gap-y-2">
          <li className="flex items-center gap-1.75">
            <WorkMark className="size-5" />
            Trabalha
          </li>
          <li className="flex items-center gap-1.75">
            <OffMark />
            Folga
          </li>
          {holidays.map(({ date, holiday }) => (
            <li key={date} className="wrap-anywhere">
              <span className="font-medium text-warning">
                {Number(date.slice(8))}
              </span>{" "}
              {holiday}
            </li>
          ))}
        </ul>
        {isAdmin && (
          <p>
            Selecione um dia para alternar entre trabalho e folga. Férias e
            ausência mudam na visão do mês.
          </p>
        )}
      </div>
    </Panel>
  );
}

type StatusCellProps = {
  /** Sem situação, a pessoa não faz parte da equipe no dia. */
  status: AssignmentStatus | undefined;
  isUnsaved: boolean;
  label: string;
  isDisabled: boolean;
  /** Só para quem pode mudar a escala. */
  onToggle?: () => void;
};

function StatusCell({
  status,
  isUnsaved,
  label,
  isDisabled,
  onToggle,
}: StatusCellProps) {
  if (!status) {
    return null;
  }
  if (status === "VACATION" || status === "ABSENCE") {
    return (
      <Badge
        tone={status === "VACATION" ? "vacation" : "neutral"}
        className="px-2 text-[0.8125rem] first-letter:uppercase"
      >
        {statusLabels[status]}
      </Badge>
    );
  }
  const mark = status === "WORK" ? <WorkMark /> : <OffMark />;
  if (!onToggle) {
    return (
      <span className="mx-auto grid size-11 place-items-center">
        <span className="sr-only">{statusLabels[status]}</span>
        {mark}
      </span>
    );
  }
  return (
    <button
      type="button"
      aria-pressed={status === "WORK"}
      aria-label={isUnsaved ? `${label}, não salvo` : label}
      aria-disabled={isDisabled}
      onClick={onToggle}
      className="group mx-auto grid size-11 place-items-center rounded-full transition-colors hover:bg-muted"
    >
      <span
        className={cn(
          "grid size-9 place-items-center rounded-full",
          isUnsaved && "outline-2 outline-offset-1 outline-link outline-dashed",
        )}
      >
        {mark}
      </span>
    </button>
  );
}

function WorkMark({ className }: { className?: string }) {
  return (
    <span
      aria-hidden
      className={cn(
        "grid size-9 place-items-center rounded-full bg-success-soft text-success",
        className,
      )}
    >
      <Check className="size-[55%]" strokeWidth={2.5} />
    </span>
  );
}

function OffMark() {
  return (
    <span
      aria-hidden
      className="size-3 rounded-full border-[2.5px] border-danger"
    />
  );
}
