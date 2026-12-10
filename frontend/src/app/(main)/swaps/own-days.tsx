"use client";

import { RequestSwap } from "@/components/request-swap";
import { useAccount } from "@/components/session-gate";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Panel } from "@/components/ui/panel";
import { formatShortMonth, formatWeekday } from "@/lib/dates";
import { useSwapOptions, useSwaps } from "@/lib/swaps";
import { capitalize, relativeDay, shortDate } from "@/lib/texts";
import { useToday } from "@/lib/today";

const SHOWN = 5;

/** Os próximos dias de trabalho que podem ser trocados, ou que já estão em uma troca aberta. */
export function OwnDays() {
  const { employeeId } = useAccount();
  const today = useToday();
  const options = useSwapOptions(null);
  const open = useSwaps("open");

  // Na troca aberta, o dia que a pessoa deixaria.
  const inSwap = (open.data?.swaps ?? []).map((swap) =>
    swap.requester.employeeId === employeeId
      ? swap.requesterDate
      : swap.colleagueDate,
  );
  const days = [
    ...(options.data?.dates ?? []).map((date) => ({ date, inSwap: false })),
    ...inSwap.map((date) => ({ date, inSwap: true })),
  ]
    .sort((a, b) => a.date.localeCompare(b.date))
    .slice(0, SHOWN);

  return (
    <Panel aria-labelledby="own-days-title">
      <h2 id="own-days-title">Seus próximos dias</h2>
      <p className="mt-1 text-muted-foreground">
        Fins de semana e feriados em que você trabalha, e dias úteis que dá para
        trocar por uma folga na mesma semana.
      </p>
      {!options.data || !open.data || !today ? (
        options.isError || open.isError ? (
          <p role="alert" className="mt-4">
            Não foi possível falar com o servidor. Tente de novo em instantes.
          </p>
        ) : (
          <p role="status" className="mt-4 text-muted-foreground">
            Carregando…
          </p>
        )
      ) : days.length === 0 ? (
        <p className="mt-4">Nenhum nos meses publicados.</p>
      ) : (
        <ul className="mt-2 divide-y">
          {days.map(({ date, inSwap }) => (
            <li key={date} className="flex items-center gap-4 py-3">
              <span
                aria-hidden
                className="grid size-14 shrink-0 place-content-center rounded-2xl bg-link-soft text-center leading-none text-link"
              >
                <b className="text-xl font-semibold font-stretch-semi-expanded">
                  {Number(date.slice(8))}
                </b>
                <span className="text-sm">{formatShortMonth(date)}</span>
              </span>
              <div className="grid min-w-0 flex-1 gap-1">
                <strong className="font-semibold">
                  {capitalize(formatWeekday(date))}
                </strong>
                <span className="text-sm text-muted-foreground">
                  {capitalize(relativeDay(today, date))}
                </span>
              </div>
              {inSwap ? (
                <Badge>Em troca</Badge>
              ) : (
                <RequestSwap
                  date={date}
                  render={
                    <Button
                      variant="link"
                      aria-label={`Trocar ${shortDate(date)}`}
                    />
                  }
                >
                  Trocar
                </RequestSwap>
              )}
            </li>
          ))}
        </ul>
      )}
    </Panel>
  );
}
