import { addDays, formatMonthName, formatPeriod, nextDay } from "@/lib/dates";
import type { Day, Person } from "@/lib/months";
import { joinNames, statusOf, weekdayIndex } from "@/lib/schedule";
import { weekdays } from "@/lib/schedule-rules";

/** Dias em que ninguém trabalha. */
export function emptyDates(days: Day[]) {
  return days
    .filter(({ assignments }) =>
      assignments.every(({ status }) => status !== "WORK"),
    )
    .map(({ date }) => date);
}

/** "Ninguém trabalha em 2, 3 e 9 de janeiro.", com uma mensagem por mês. */
export function describeEmpty(dates: string[]) {
  const months = new Map<string, string[]>();
  for (const date of dates) {
    const month = date.slice(0, 7);
    months.set(month, [
      ...(months.get(month) ?? []),
      String(Number(date.slice(8))),
    ]);
  }
  return [...months].map(
    ([month, days]) =>
      `Ninguém trabalha em ${joinNames(days)} de ${formatMonthName(`${month}-01`)}.`,
  );
}

/** Quem está de plantão nas férias ou durante uma ausência, com uma mensagem por período. */
export function describeOnCallAway(
  days: Day[],
  nameOf: (employeeId: number) => string,
) {
  const periods: {
    employeeId: number;
    status: "VACATION" | "ABSENCE";
    first: string;
    last: string;
  }[] = [];
  for (const day of days) {
    const { date, onCallEmployeeId: employeeId } = day;
    const status = employeeId === null ? undefined : statusOf(day, employeeId);
    if (
      employeeId === null ||
      (status !== "VACATION" && status !== "ABSENCE")
    ) {
      continue;
    }
    const previous = periods.at(-1);
    if (
      previous?.employeeId === employeeId &&
      previous.status === status &&
      nextDay(previous.last) === date
    ) {
      previous.last = date;
    } else {
      periods.push({ employeeId, status, first: date, last: date });
    }
  }
  return periods.map(
    ({ employeeId, status, first, last }) =>
      `${nameOf(employeeId)} está de plantão ${status === "VACATION" ? "nas férias" : "durante a ausência"}: ${formatPeriod(first, last, first.slice(0, 4))}.`,
  );
}

type MissingWeek = { employeeId: number; monday: string };

/**
 * Semanas em que alguém com folga fixa trabalha em todos os dias úteis. Só conta a semana com os cinco dias úteis
 * entre os informados, e em que a pessoa faz parte da equipe no dia de folga fixa. Uma semana pela metade não é
 * julgada: a folga pode estar na parte que ficou de fora. Folga em feriado não conta, porque o
 * feriado não substitui a folga fixa. Férias e ausência contam como dia sem trabalho.
 */
export function missingWeekdaysOff(days: Day[], people: Person[]) {
  const weeks = new Map<string, Day[]>();
  for (const day of days) {
    const index = weekdayIndex(day.date);
    if (index < 5) {
      const monday = addDays(day.date, -index);
      weeks.set(monday, [...(weeks.get(monday) ?? []), day]);
    }
  }
  const missing: MissingWeek[] = [];
  for (const [monday, weekDays] of weeks) {
    if (weekDays.length < 5) {
      continue;
    }
    for (const { employeeId, fixedDayOff } of people) {
      if (fixedDayOff === null) {
        continue;
      }
      const fixedDay = weekDays.find(
        ({ date }) => weekdayIndex(date) === weekdays.indexOf(fixedDayOff),
      );
      if (
        statusOf(fixedDay, employeeId) !== undefined &&
        weekDays
          .filter(({ holiday }) => holiday === null)
          .every((day) => {
            const status = statusOf(day, employeeId);
            return status === undefined || status === "WORK";
          })
      ) {
        missing.push({ employeeId, monday });
      }
    }
  }
  return missing;
}

/** Só o que aparece depois de uma mudança, e não o que já faltava antes dela. */
export function newMissingWeekdaysOff(
  before: Day[],
  after: Day[],
  people: Person[],
) {
  const key = ({ employeeId, monday }: MissingWeek) =>
    `${employeeId} ${monday}`;
  const already = new Set(missingWeekdaysOff(before, people).map(key));
  return missingWeekdaysOff(after, people).filter(
    (week) => !already.has(key(week)),
  );
}

/** "Ana fica sem folga no meio da semana de 4 a 8 de janeiro." */
export function describeMissingWeekdaysOff(
  weeks: MissingWeek[],
  nameOf: (employeeId: number) => string,
) {
  return weeks.map(
    ({ employeeId, monday }) =>
      `${nameOf(employeeId)} fica sem folga no meio da semana de ${formatPeriod(monday, addDays(monday, 4), monday.slice(0, 4))}.`,
  );
}
