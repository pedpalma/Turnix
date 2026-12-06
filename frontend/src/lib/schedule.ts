import type { AssignmentStatus, Day, MonthDetails, Person } from "@/lib/months";

export const statusLabels: Record<AssignmentStatus, string> = {
  WORK: "trabalha",
  OFF: "folga",
  VACATION: "férias",
  ABSENCE: "ausência",
};

/** "Ana, Bia e Caio" */
export function joinNames(names: string[]) {
  return names.length < 2
    ? names.join()
    : `${names.slice(0, -1).join(", ")} e ${names.at(-1)}`;
}

export function isWeekend(date: string) {
  return weekdayIndex(date) > 4;
}

/** Sábado, domingo ou feriado: só parte da equipe trabalha. */
export function isSpecial({ date, holiday }: Day) {
  return holiday !== null || isWeekend(date);
}

/** De 0, na segunda-feira, a 6, no domingo. */
export function weekdayIndex(date: string) {
  return (new Date(`${date}T00:00:00Z`).getUTCDay() + 6) % 7;
}

export function statusOf(day: Day | undefined, employeeId: number) {
  return day?.assignments.find(
    (assignment) => assignment.employeeId === employeeId,
  )?.status;
}

/** Semanas de segunda a domingo. A primeira e a última podem ser incompletas. */
export function weeksOf(days: Day[]) {
  const weeks: Day[][] = [];
  for (const day of days) {
    if (weeks.length === 0 || weekdayIndex(day.date) === 0) {
      weeks.push([]);
    }
    weeks.at(-1)!.push(day);
  }
  return weeks;
}

export type AwayPeriod = {
  employeeId: number;
  status: AssignmentStatus;
  /** Posição do primeiro dia na semana. */
  start: number;
  length: number;
};

/**
 * Férias e ausências da semana, em linhas. Um período fica na mesma linha do começo ao fim,
 * para ser desenhado como uma faixa só.
 */
export function awayLanes(week: Day[], person: number | null) {
  const periods: AwayPeriod[] = [];
  week.forEach((day, index) => {
    for (const { employeeId, status } of day.assignments) {
      const isShown = person === null || employeeId === person;
      if (!isShown || status === "WORK" || status === "OFF") {
        continue;
      }
      const current = periods.find(
        (period) =>
          period.employeeId === employeeId &&
          period.status === status &&
          period.start + period.length === index,
      );
      if (current) {
        current.length++;
      } else {
        periods.push({ employeeId, status, start: index, length: 1 });
      }
    }
  });

  const lanes: AwayPeriod[][] = [];
  for (const period of periods) {
    const free = lanes.find((lane) => {
      const last = lane.at(-1)!;
      return last.start + last.length <= period.start;
    });
    if (free) {
      free.push(period);
    } else {
      lanes.push([period]);
    }
  }
  return lanes;
}

/** Nomes do mês, com "Você" no lugar da própria pessoa. */
export function nameFinder(
  { people }: Pick<MonthDetails, "people">,
  ownEmployeeId: number | null,
) {
  const names = new Map(
    people.map(({ employeeId, name }) => [employeeId, name]),
  );
  return (employeeId: number) =>
    employeeId === ownEmployeeId ? "Você" : (names.get(employeeId) ?? "");
}

/** Letras que cabem no celular: uma, ou duas para quem divide a inicial com outra pessoa. */
export function initialsOf(people: Person[]) {
  const first = (name: string) => [...name][0]?.toUpperCase() ?? "";
  return new Map(
    people.map(({ employeeId, name }) => {
      const isShared = people.some(
        (other) =>
          other.employeeId !== employeeId && first(other.name) === first(name),
      );
      const [, secondWord] = name.split(" ");
      const second = [...(secondWord ?? name.slice(1))][0] ?? "";
      return [employeeId, isShared ? first(name) + second : first(name)];
    }),
  );
}

/** Mês que a tela abre: o atual, o próximo que existir ou, na falta deles, o último. */
export function defaultMonth(months: string[], today: string) {
  return months.find((month) => month >= today.slice(0, 7)) ?? months.at(-1);
}
