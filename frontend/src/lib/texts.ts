import { addDays, formatDay, formatShortDay, formatWeekday } from "@/lib/dates";

/** "hoje", "amanhã" ou "em 5 dias" */
export function relativeDay(today: string, date: string) {
  const days = Math.round(
    (Date.parse(date) - Date.parse(today)) / (24 * 60 * 60 * 1000),
  );
  return days === 0 ? "hoje" : days === 1 ? "amanhã" : `em ${days} dias`;
}

/** "só hoje", "até domingo" ou "até 3 de janeiro" */
export function untilText(today: string, until: string) {
  if (until === today) {
    return "só hoje";
  }
  return until < addDays(today, 7)
    ? `até ${formatWeekday(until).replace("-feira", "")}`
    : `até ${formatDay(until)}`;
}

/** "sáb, 12 dez" */
export function shortDate(date: string) {
  return `${formatWeekday(date).slice(0, 3)}, ${formatShortDay(date)}`;
}

export function capitalize(text: string) {
  return text[0].toUpperCase() + text.slice(1);
}
