import { formatMonthName, formatPeriod, nextDay } from "@/lib/dates";
import type { Day } from "@/lib/months";
import { joinNames, statusOf } from "@/lib/schedule";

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
