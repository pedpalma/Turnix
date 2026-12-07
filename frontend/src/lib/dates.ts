// Datas da API vêm como "2030-01-31", sem horário. Em UTC, o dia não muda com o fuso do aparelho.
function formatter(options: Intl.DateTimeFormatOptions) {
  const format = new Intl.DateTimeFormat("pt-BR", {
    timeZone: "UTC",
    ...options,
  });
  return (date: string) => format.format(new Date(`${date}T00:00:00Z`));
}

/** "31 de janeiro" */
export const formatDay = formatter({ day: "numeric", month: "long" });

/** "janeiro de 2030", a partir de "2030-01" */
export function formatMonth(month: string) {
  return monthAndYear(`${month}-01`);
}

const monthAndYear = formatter({ month: "long", year: "numeric" });

/** "janeiro" */
export const formatMonthName = formatter({ month: "long" });

/** "quinta-feira" */
export const formatWeekday = formatter({ weekday: "long" });

/** "Sáb" */
export function formatShortWeekday(date: string) {
  const weekday = shortWeekday(date).replace(".", "");
  return weekday[0].toUpperCase() + weekday.slice(1);
}

const shortWeekday = formatter({ weekday: "short" });

/** "jan" */
export function formatShortMonth(date: string) {
  return shortMonth(date).replace(".", "");
}

const shortMonth = formatter({ month: "short" });

/** "31 jan" */
export function formatShortDay(date: string) {
  return `${Number(date.slice(8))} ${formatShortMonth(date)}`;
}

/** Dia seguinte, no mesmo formato. */
export function nextDay(date: string) {
  return addDays(date, 1);
}

export function addDays(date: string, days: number) {
  const next = new Date(`${date}T00:00:00Z`);
  next.setUTCDate(next.getUTCDate() + days);
  return next.toISOString().slice(0, 10);
}

/**
 * "31 de janeiro", "4 a 10 de janeiro" ou "28 de dezembro de 2029 a 3 de janeiro de 2030"
 *
 * @param currentYear ano que não precisa aparecer, como "2030"
 */
export function formatPeriod(first: string, last: string, currentYear: string) {
  const [firstYear, lastYear] = [first.slice(0, 4), last.slice(0, 4)];
  if (firstYear !== lastYear) {
    return `${formatDay(first)} de ${firstYear} a ${formatDay(last)} de ${lastYear}`;
  }
  const isSameMonth = first.slice(0, 7) === last.slice(0, 7);
  const start = isSameMonth ? Number(first.slice(8)) : formatDay(first);
  return (
    (first === last ? "" : `${start} a `) +
    formatDay(last) +
    (lastYear === currentYear ? "" : ` de ${lastYear}`)
  );
}

const instantDate = new Intl.DateTimeFormat("en-CA", {
  timeZone: "America/Sao_Paulo",
});

/** Data em São Paulo de um instante, como "2030-01-31". */
export function dateOf(instant: string | Date) {
  return instantDate.format(new Date(instant));
}

const instantTime = new Intl.DateTimeFormat("pt-BR", {
  timeZone: "America/Sao_Paulo",
  hour: "2-digit",
  minute: "2-digit",
});

/** "09:05", em São Paulo */
export function timeOf(instant: string) {
  return instantTime.format(new Date(instant));
}

/** "17 de dezembro de 2026, às 09:05", em São Paulo */
export function formatDateTime(instant: string) {
  const date = dateOf(instant);
  return `${formatDay(date)} de ${date.slice(0, 4)}, às ${timeOf(instant)}`;
}
