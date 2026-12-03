"use client";

import { useToday } from "@/lib/today";

const longDate = new Intl.DateTimeFormat("pt-BR", {
  weekday: "long",
  day: "numeric",
  month: "long",
  timeZone: "UTC",
});

/** Data de hoje por extenso. */
export function TodayLabel() {
  const today = useToday();
  return (
    <p className="min-h-[1lh] first-letter:uppercase">
      {today && longDate.format(new Date(today))}
    </p>
  );
}

/** Calendário do mês atual, só decorativo, com a semana começando na segunda-feira. */
export function MonthToday() {
  const today = useToday();
  if (!today) {
    return null;
  }
  const [year, month, day] = today.split("-").map(Number);
  const firstWeekday = new Date(Date.UTC(year, month - 1, 1)).getUTCDay();
  const length = new Date(Date.UTC(year, month, 0)).getUTCDate();

  return (
    <div
      aria-hidden
      className="grid max-w-110 grid-cols-7 justify-items-center gap-y-1 text-[1.0625rem] font-stretch-semi-expanded"
    >
      {Array.from({ length }, (_, index) => (
        <span
          key={index}
          style={
            index === 0
              ? { gridColumnStart: ((firstWeekday + 6) % 7) + 1 }
              : undefined
          }
          className={
            index + 1 === day
              ? "grid size-11.5 place-items-center rounded-full bg-white font-semibold text-primary"
              : "grid size-11.5 place-items-center"
          }
        >
          {index + 1}
        </span>
      ))}
    </div>
  );
}
