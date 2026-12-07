"use client";

import { useAccount } from "@/components/session-gate";
import { Badge } from "@/components/ui/badge";
import { Panel } from "@/components/ui/panel";
import { formatShortMonth, formatWeekday } from "@/lib/dates";
import type { Dashboard } from "@/lib/dashboard";
import type { Day } from "@/lib/months";
import { statusLabels, statusOf } from "@/lib/schedule";

import { capitalize, relativeDay } from "@/lib/texts";

export function UpcomingHolidays({ dashboard }: { dashboard: Dashboard }) {
  const { today, holidays } = dashboard;
  return (
    <Panel aria-labelledby="holidays-title">
      <h2 id="holidays-title">Próximos feriados</h2>
      <ul className="mt-2 divide-y">
        {holidays.map(({ date, name, day }) => (
          <li key={date} className="flex items-center gap-4 py-3">
            <span
              aria-hidden
              className="grid size-14 shrink-0 place-content-center rounded-2xl bg-warning-soft text-center leading-none text-warning"
            >
              <b className="text-xl font-semibold font-stretch-semi-expanded">
                {Number(date.slice(8))}
              </b>
              <span className="text-sm">{formatShortMonth(date)}</span>
            </span>
            <div className="grid min-w-0 justify-items-start gap-1">
              <strong className="font-semibold wrap-anywhere">{name}</strong>
              <span className="text-sm text-muted-foreground">
                {capitalize(formatWeekday(date))}, {relativeDay(today, date)}
              </span>
              {day && <HolidayTag day={day} />}
            </div>
          </li>
        ))}
      </ul>
    </Panel>
  );
}

function HolidayTag({ day }: { day: Day }) {
  const { employeeId: ownEmployeeId } = useAccount();
  if (ownEmployeeId === null) {
    const working = day.assignments.filter(
      ({ status }) => status === "WORK",
    ).length;
    return (
      <Badge tone={working === 0 ? "warning" : "neutral"}>
        {working === 1 ? "1 na escala" : `${working} na escala`}
      </Badge>
    );
  }
  const status = statusOf(day, ownEmployeeId);
  if (!status) {
    return null;
  }
  return status === "WORK" ? (
    <Badge tone="info">Você trabalha</Badge>
  ) : status === "OFF" ? (
    <Badge>Você folga</Badge>
  ) : (
    <Badge tone={status === "VACATION" ? "vacation" : "neutral"}>
      {capitalize(statusLabels[status])}
    </Badge>
  );
}
