"use client";

import { Greeting } from "@/components/greeting";
import { Loading, LoadError } from "@/components/loading";
import { useAccount } from "@/components/session-gate";
import { formatDay, formatWeekday } from "@/lib/dates";
import { useDashboard, type Dashboard } from "@/lib/dashboard";
import { isSpecial, joinNames, nameFinder } from "@/lib/schedule";
import { seesEverything } from "@/lib/session";

import { Attention } from "./attention";
import { Highlight } from "./highlight";
import { NextDays } from "./next-days";
import { SwapsSummary } from "./swaps-summary";
import { UpcomingHolidays } from "./upcoming-holidays";
import { untilText } from "@/lib/texts";

export function Home() {
  const { role } = useAccount();
  const { data, errorUpdateCount, isFetching, refetch } = useDashboard();

  return (
    <>
      <Greeting />
      {data ? (
        <>
          <Summary dashboard={data} />
          <div className="mt-6 grid items-start gap-5 lg:grid-cols-[minmax(0,1fr)_360px]">
            <div className="grid min-w-0 gap-5">
              <Highlight dashboard={data} />
              <NextDays dashboard={data} />
            </div>
            <div className="grid gap-5">
              {seesEverything(role) && <Attention dashboard={data} />}
              <SwapsSummary />
              <UpcomingHolidays dashboard={data} />
            </div>
          </div>
        </>
      ) : errorUpdateCount > 0 ? (
        <LoadError
          isRetrying={isFetching}
          onRetry={() => refetch({ cancelRefetch: false })}
        />
      ) : (
        <Loading />
      )}
    </>
  );
}

/** Data de hoje, quem trabalha e quem está de plantão. */
function Summary({ dashboard }: { dashboard: Dashboard }) {
  const { employeeId: ownEmployeeId, role } = useAccount();
  const { today, days, onCall } = dashboard;
  const nameOf = nameFinder(dashboard, ownEmployeeId);
  const day = days.find(({ date }) => date === today);
  const date = `${formatWeekday(today)}, ${formatDay(today)}`;

  const sentences = [`${date[0].toUpperCase()}${date.slice(1)}.`];
  if (!day) {
    sentences.push(
      seesEverything(role)
        ? "A escala de hoje ainda não foi criada."
        : "A escala de hoje ainda não foi publicada.",
    );
  } else {
    const working = day.assignments.filter(({ status }) => status === "WORK");
    const names = joinNames(
      working.map(({ employeeId }) => nameOf(employeeId)),
    ).replace("Você", "você");
    sentences.push(
      working.length === 0
        ? "Hoje ninguém trabalha."
        : !isSpecial(day) && working.length === day.assignments.length
          ? "Hoje todos trabalham."
          : `Hoje ${working.length === 1 ? "trabalha" : "trabalham"} ${names}.`,
    );
    if (onCall) {
      sentences.push(
        `${nameOf(onCall.employeeId)} está de plantão ${untilText(today, onCall.until)}.`,
      );
    }
  }
  return <p className="mt-1.5 text-muted-foreground">{sentences.join(" ")}</p>;
}
