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

/** "quinta-feira" */
export const formatWeekday = formatter({ weekday: "long" });

/** "jan" */
export function formatShortMonth(date: string) {
  return shortMonth(date).replace(".", "");
}

const shortMonth = formatter({ month: "short" });

/** Dia seguinte, no mesmo formato. */
export function nextDay(date: string) {
  const next = new Date(`${date}T00:00:00Z`);
  next.setUTCDate(next.getUTCDate() + 1);
  return next.toISOString().slice(0, 10);
}
