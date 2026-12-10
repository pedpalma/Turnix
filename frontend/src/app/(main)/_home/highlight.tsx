"use client";

import { ArrowUpRight } from "lucide-react";
import Link from "next/link";

import { useAccount } from "@/components/session-gate";
import { buttonVariants } from "@/components/ui/button";
import { formatDay, formatMonthName, formatShortWeekday } from "@/lib/dates";
import { dayHref, type Dashboard } from "@/lib/dashboard";
import type { Day } from "@/lib/months";
import { joinNames, nameFinder, statusLabels } from "@/lib/schedule";
import { seesEverything } from "@/lib/session";

import { capitalize, relativeDay, shortDate } from "@/lib/texts";

/** Painel azul com o próximo fim de semana ou feriado. */
export function Highlight({ dashboard }: { dashboard: Dashboard }) {
  const { employeeId: ownEmployeeId, role } = useAccount();
  // O RH vê como o admin: a equipe toda.
  const isAdmin = seesEverything(role);
  const nameOf = nameFinder(dashboard, ownEmployeeId);
  const { today, nextSpecialDays, nextOff, ownOnCallFrom, onCall } = dashboard;
  const [day, sunday] = nextSpecialDays;
  const workingIn = ({ assignments }: Day) =>
    assignments
      .filter(({ status }) => status === "WORK")
      .map(({ employeeId }) => nameOf(employeeId));

  const title = isAdmin
    ? day?.holiday
      ? "Próximo feriado"
      : "Próximo fim de semana"
    : day?.holiday
      ? "Seu próximo feriado de trabalho"
      : "Seu próximo fim de semana de trabalho";

  let description = "";
  if (day && sunday) {
    const saturdayNames = joinNames(workingIn(day)) || "ninguém";
    const sundayNames = joinNames(workingIn(sunday)) || "ninguém";
    description = capitalize(
      `${saturdayNames} no sábado, ${sundayNames} no domingo`,
    );
  } else if (day) {
    const others = day.assignments
      .filter(
        ({ employeeId, status }) =>
          status === "WORK" && employeeId !== ownEmployeeId,
      )
      .map(({ employeeId }) => nameOf(employeeId));
    const company = others.length
      ? `com ${joinNames(others)}`
      : isAdmin
        ? "sem ninguém na escala"
        : "só você na escala";
    description = `${capitalize(relativeDay(today, day.date))}, ${company}`;
  }

  const pills = isAdmin
    ? [onCall && `Plantão agora: ${nameOf(onCall.employeeId)}`]
    : [
        nextOff &&
          `Próxima folga: ${nextOff.status === "OFF" ? "" : `${statusLabels[nextOff.status]}, `}${nextOff.date === today ? "hoje" : shortDate(nextOff.date)}`,
        ownOnCallFrom &&
          (ownOnCallFrom === today
            ? "Você está de plantão"
            : `Seu plantão começa ${relativeDay(today, ownOnCallFrom)}`),
      ];

  return (
    <section
      aria-labelledby="highlight-title"
      className="relative rounded-[30px] bg-primary px-6 py-6.5 text-primary-foreground md:px-8 md:py-7.5"
    >
      {day && (
        <div className="notch grid h-19 w-19 place-items-end justify-items-end">
          <Link
            href={dayHref(day.date)}
            aria-label={`Ver ${formatDay(day.date)} na escala`}
            className={`${buttonVariants({ variant: "icon" })} size-15 text-foreground`}
          >
            <ArrowUpRight aria-hidden className="size-6.5" />
          </Link>
        </div>
      )}
      <h2 id="highlight-title" className="pr-16 text-base font-normal">
        {title}
      </h2>
      {day ? (
        <>
          <p className="mt-4 text-5xl leading-none tracking-tight font-stretch-expanded">
            <span className="sr-only">{formatDay(day.date)}</span>
            <span aria-hidden>
              {formatShortWeekday(day.date)} {Number(day.date.slice(8))}{" "}
              <span className="text-2xl">{formatMonthName(day.date)}</span>
            </span>
          </p>
          {day.holiday && (
            <p className="mt-2 font-semibold wrap-anywhere">{day.holiday}</p>
          )}
          <p className="mt-3 wrap-anywhere">{description}</p>
        </>
      ) : (
        <p className="mt-4">
          {isAdmin
            ? "Nenhum na escala criada."
            : "Nenhum na escala publicada até agora."}
        </p>
      )}
      {pills.some(Boolean) && (
        <ul className="mt-5 flex flex-wrap gap-2">
          {pills.filter(Boolean).map((pill) => (
            <li
              key={String(pill)}
              className="rounded-full bg-black/20 px-3.5 py-1.5 text-sm font-medium"
            >
              {pill}
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
