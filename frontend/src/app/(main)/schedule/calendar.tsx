"use client";

import { cn } from "cn";
import { MessageSquareText } from "lucide-react";
import { Fragment } from "react";

import { useAccount } from "@/components/session-gate";
import { Badge } from "@/components/ui/badge";
import { Panel } from "@/components/ui/panel";
import { formatDay, formatWeekday } from "@/lib/dates";
import type { Day, MonthDetails } from "@/lib/months";
import {
  awayLanes,
  initialsOf,
  isSpecial,
  joinNames,
  nameFinder,
  statusLabels,
  statusOf,
  weekdayIndex,
  weeksOf,
  type AwayPeriod,
} from "@/lib/schedule";

import { dotStatusOf, StatusDot, type DotStatus } from "./status-dot";

const weekdays = ["Seg", "Ter", "Qua", "Qui", "Sex", "Sáb", "Dom"];

type CalendarProps = {
  month: MonthDetails;
  /** Pessoa mostrada, ou null para a equipe toda. */
  person: number | null;
  selected: string;
  today: string;
  onSelect: (date: string) => void;
};

export function Calendar({
  month,
  person,
  selected,
  today,
  onSelect,
}: CalendarProps) {
  const { employeeId: ownEmployeeId } = useAccount();
  const nameOf = nameFinder(month, ownEmployeeId);
  const initials = initialsOf(month.people);
  // Um funcionário vê sempre a própria situação na bolinha.
  const dotPerson = ownEmployeeId ?? person;

  return (
    <Panel className="px-2 py-3.5 md:px-5.5 md:py-4.5">
      <div className="grid grid-cols-7 md:grid-cols-[92px_repeat(7,minmax(0,1fr))]">
        <span className="pb-3 text-sm text-muted-foreground max-md:hidden">
          Plantão
        </span>
        {weekdays.map((weekday) => (
          <span
            key={weekday}
            aria-hidden
            className="pb-2 text-center text-sm text-muted-foreground md:px-2.5 md:pb-3 md:text-left"
          >
            {weekday}
          </span>
        ))}
        {weeksOf(month.days).map((week) => (
          <Fragment key={week[0].date}>
            <OnCallCell week={week} today={today} nameOf={nameOf} />
            <EmptyCells from={0} to={weekdayIndex(week[0].date)} />
            {week.map((day, index) => (
              <DayButton
                key={day.date}
                day={day}
                lanes={awayLanes(week, person)}
                index={index}
                person={person}
                dotPerson={dotPerson}
                ownEmployeeId={ownEmployeeId}
                nameOf={nameOf}
                initials={initials}
                isToday={day.date === today}
                isPast={day.date < today}
                isSelected={day.date === selected}
                onSelect={() => onSelect(day.date)}
              />
            ))}
            <EmptyCells
              from={weekdayIndex(week[0].date) + week.length}
              to={7}
            />
          </Fragment>
        ))}
      </div>
      <Legend
        person={dotPerson}
        isOwn={ownEmployeeId !== null}
        showsTeam={person === null}
      />
    </Panel>
  );
}

/** Dias da semana que são de outro mês. */
function EmptyCells({ from, to }: { from: number; to: number }) {
  return Array.from({ length: to - from }, (_, index) => (
    <div key={index} className="md:border-t" />
  ));
}

type OnCallCellProps = {
  week: Day[];
  today: string;
  nameOf: (employeeId: number) => string;
};

/** Uma semana tem mais de um nome quando o plantão muda no meio dela. */
function OnCallCell({ week, today, nameOf }: OnCallCellProps) {
  const ids = new Set(week.map(({ onCallEmployeeId }) => onCallEmployeeId));
  const names = joinNames(
    [...ids].filter((id) => id !== null).map((id) => nameOf(id)),
  );
  return (
    <div className="col-start-1 border-t pt-3.25 pr-1 text-sm wrap-anywhere text-muted-foreground max-md:hidden">
      {week.some(({ date }) => date === today) && names ? (
        <Badge tone="success" className="-ml-1 rounded-xl whitespace-normal">
          {names}
        </Badge>
      ) : (
        names || "Ninguém"
      )}
    </div>
  );
}

type DayButtonProps = {
  day: Day;
  /** Férias e ausências da semana. */
  lanes: AwayPeriod[][];
  /** Posição do dia na semana. */
  index: number;
  person: number | null;
  dotPerson: number | null;
  ownEmployeeId: number | null;
  nameOf: (employeeId: number) => string;
  initials: Map<number, string>;
  isToday: boolean;
  isPast: boolean;
  isSelected: boolean;
  onSelect: () => void;
};

function DayButton({
  day,
  lanes,
  index,
  person,
  dotPerson,
  ownEmployeeId,
  nameOf,
  initials,
  isToday,
  isPast,
  isSelected,
  onSelect,
}: DayButtonProps) {
  const { date, holiday, note } = day;
  const shown = day.assignments.filter(
    ({ employeeId }) => person === null || employeeId === person,
  );
  const hasAway = shown.some(
    ({ status }) => status === "VACATION" || status === "ABSENCE",
  );
  const working = shown
    .filter(({ status }) => status === "WORK")
    .sort(
      (a, b) =>
        Number(b.employeeId === ownEmployeeId) -
        Number(a.employeeId === ownEmployeeId),
    );
  const off = shown.filter(({ status }) => status === "OFF");
  const dot = dotStatusOf(day, dotPerson);

  return (
    <button
      type="button"
      aria-pressed={isSelected}
      aria-current={isToday ? "date" : undefined}
      onClick={onSelect}

      className={cn(
        "relative flex min-h-16 min-w-0 flex-col items-center gap-px py-0.75 text-sm leading-snug transition-colors hover:bg-muted focus-visible:z-1 focus-visible:rounded-2xl focus-visible:-outline-offset-3 md:min-h-28 md:items-start md:gap-0.5 md:border-t md:px-2.25 md:pt-1.75 md:pb-2.5 md:text-left",
        isPast && "text-muted-foreground",
      )}
    >
      <span className="sr-only">{describe(day, dotPerson, nameOf)}</span>
      <span aria-hidden className="contents">
        <span className="relative flex items-center gap-1.25 md:mb-0.75 md:-ml-1">
          <b
            className={cn(
              "grid size-10 place-items-center rounded-full text-lg font-medium font-stretch-semi-expanded md:size-8.5 md:text-[1.0625rem]",
              holiday !== null &&
                "max-md:text-warning max-md:inset-ring-2 max-md:inset-ring-warning",
              isToday && "border-2 border-dashed border-link text-link",
              isSelected &&
                "border-0 bg-primary text-primary-foreground max-md:text-primary-foreground max-md:inset-ring-0",
            )}
          >
            {Number(date.slice(8))}
          </b>
          {dot && (
            <StatusDot
              status={dot}
              className="max-md:absolute max-md:top-px max-md:right-px max-md:size-2.5 max-md:outline-2 max-md:outline-card"
            />
          )}
        </span>
        <AwayBars lanes={lanes} index={index} nameOf={nameOf} />
        {/* Depois das faixas, para elas ficarem na mesma altura em todos os dias. */}
        {holiday !== null && (
          <span className="mb-0.75 leading-tight font-medium wrap-anywhere text-warning max-md:hidden">
            {holiday}
          </span>
        )}
        {isSpecial(day) ? (
          <WorkingNames
            ids={working.map(({ employeeId }) => employeeId)}
            ownEmployeeId={ownEmployeeId}
            nameOf={nameOf}
            initials={initials}
            emptyLabel={
              shown.length === 0 || hasAway
                ? null
                : person === null
                  ? "Ninguém"
                  : "Folga"
            }
          />
        ) : (
          <OffNames
            ids={off.map(({ employeeId }) => employeeId)}
            nameOf={nameOf}
            initials={initials}
          />
        )}
        {note !== null && (
          <span className="flex max-w-full gap-1.25 leading-tight text-muted-foreground md:mt-1">
            <MessageSquareText className="size-3.5 shrink-0 md:mt-px" />
            <span className="line-clamp-2 wrap-anywhere max-md:hidden">
              {note}
            </span>
          </span>
        )}
      </span>
    </button>
  );
}

type AwayBarsProps = {
  lanes: AwayPeriod[][];
  index: number;
  nameOf: (employeeId: number) => string;
};

/** Pedaço de cada faixa neste dia, com o espaço das linhas vazias. */
function AwayBars({ lanes, index, nameOf }: AwayBarsProps) {
  const periods = lanes.map((lane) =>
    lane.find(({ start, length }) => start <= index && index < start + length),
  );
  const used = periods.slice(
    0,
    periods.findLastIndex((period) => period !== undefined) + 1,
  );
  return used.map((period, lane) => {
    if (!period) {
      return <span key={lane} className="my-1 h-1.5 md:my-px md:h-6" />;
    }
    const { employeeId, status, start, length } = period;
    const starts = index === start;
    const ends = index === start + length - 1;
    // Em um dia só, o texto precisa de mais linhas, se não houver outra faixa embaixo.
    const wraps = length === 1 && lane === used.length - 1;
    return (
      <span
        key={lane}
        data-away={employeeId}
        className={cn(
          "my-1 h-1.5 self-stretch md:-mx-2.25 md:my-px md:h-6 md:leading-6 md:font-medium",
          status === "VACATION"
            ? "bg-vacation md:bg-vacation-soft md:text-vacation"
            : "max-md:bg-[repeating-linear-gradient(90deg,var(--muted-foreground)_0_4px,transparent_4px_7px)] md:bg-border md:text-foreground",
          starts && "ml-2 rounded-l-full md:ml-0",
          ends && "mr-2 rounded-r-full md:mr-1",
          wraps && "md:h-auto md:rounded-xl md:py-0.75 md:leading-tight",
        )}
      >
        {starts && (
          <span
            // O texto ocupa a faixa inteira, por cima dos dias seguintes.
            style={{ width: `${length * 100}%` }}
            className={cn(
              "relative z-1 block px-2.5 max-md:hidden",
              wraps ? "wrap-anywhere" : "truncate",
            )}
          >
            {`${nameOf(employeeId)}, ${statusLabels[status]}`}
          </span>
        )}
      </span>
    );
  });
}

type WorkingNamesProps = {
  ids: number[];
  ownEmployeeId: number | null;
  nameOf: (employeeId: number) => string;
  initials: Map<number, string>;
  emptyLabel: string | null;
};

function WorkingNames({
  ids,
  ownEmployeeId,
  nameOf,
  initials,
  emptyLabel,
}: WorkingNamesProps) {
  const [names, hiddenNames] = limit(ids, 4);
  const [letters, hiddenLetters] = limit(ids, 3);
  return (
    <>
      {names.map((id) => (
        <span
          key={id}
          className={cn(
            "max-w-full truncate max-md:hidden",
            id === ownEmployeeId &&
              "-ml-1.25 rounded-full bg-link-soft px-2.5 font-semibold text-link",
          )}
        >
          {nameOf(id)}
        </span>
      ))}
      {hiddenNames > 0 && (
        <span className="text-muted-foreground max-md:hidden">
          mais {hiddenNames}
        </span>
      )}
      <span className="text-[0.8125rem] leading-tight tracking-wider md:hidden">
        {letters.map((id) => (
          <span
            key={id}
            className={cn(id === ownEmployeeId && "font-bold text-link")}
          >
            {initials.get(id)}
          </span>
        ))}
        {hiddenLetters > 0 && `+${hiddenLetters}`}
      </span>
      {ids.length === 0 && emptyLabel && (
        <span className="text-muted-foreground max-md:hidden">
          {emptyLabel}
        </span>
      )}
    </>
  );
}

type OffNamesProps = Pick<WorkingNamesProps, "ids" | "nameOf" | "initials">;

/** Folgas em dia de semana, quando o normal é todos trabalharem. */
function OffNames({ ids, nameOf, initials }: OffNamesProps) {
  const [letters, hiddenLetters] = limit(ids, 3);
  return (
    <>
      {ids.map((id) => (
        <span
          key={id}
          className="max-w-full truncate text-muted-foreground max-md:hidden"
        >
          {nameOf(id)}, folga
        </span>
      ))}
      {ids.length > 0 && (
        <span className="text-[0.8125rem] leading-tight tracking-wider text-muted-foreground md:hidden">
          <s>{letters.map((id) => initials.get(id)).join(" ")}</s>
          {hiddenLetters > 0 && `+${hiddenLetters}`}
        </span>
      )}
    </>
  );
}

/** Separa quantos cabem. O aviso de que há mais ocupa um dos lugares. */
function limit(ids: number[], max: number): [number[], number] {
  return ids.length > max
    ? [ids.slice(0, max - 1), ids.length - max + 1]
    : [ids, 0];
}

function describe(
  day: Day,
  person: number | null,
  nameOf: (employeeId: number) => string,
) {
  const { date, holiday, note, assignments } = day;
  const namesWith = (isWorking: boolean) =>
    joinNames(
      assignments
        .filter(({ status }) => (status === "WORK") === isWorking)
        .map(({ employeeId }) => nameOf(employeeId)),
    );
  const ownStatus = person === null ? undefined : statusOf(day, person);
  const team = isSpecial(day)
    ? `Trabalham: ${namesWith(true) || "ninguém"}`
    : namesWith(false)
      ? `Fora: ${namesWith(false)}`
      : "Todos trabalham";
  return [
    `${formatWeekday(date)}, ${formatDay(date)}`,
    holiday,
    person !== null &&
      ownStatus &&
      `${nameOf(person)}: ${statusLabels[ownStatus]}`,
    assignments.length > 0 ? team : "Ninguém na escala",
    note !== null && `Observação: ${note}`,
  ]
    .filter(Boolean)
    .join(". ");
}

function Legend({
  person,
  isOwn,
  showsTeam,
}: {
  person: number | null;
  isOwn: boolean;
  showsTeam: boolean;
}) {
  const items: [DotStatus, string][] =
    person === null
      ? [
          ["WORK", "Todos trabalham"],
          ["PARTIAL", "Parte da equipe"],
          ["OFF", "Ninguém"],
        ]
      : [
          ["WORK", isOwn ? "Você trabalha" : "Trabalha"],
          ["OFF", isOwn ? "Você folga" : "Folga"],
          ["VACATION", "Férias"],
          ["ABSENCE", "Ausência"],
        ];
  return (
    <ul className="flex flex-wrap gap-x-4.5 gap-y-2 px-2.5 pt-3.5 pb-1 text-sm text-muted-foreground md:border-t md:px-0">
      {items.map(([status, label]) => (
        <li key={status} className="flex items-center gap-1.75">
          <StatusDot status={status} />
          {label}
        </li>
      ))}
      {showsTeam && (
        <li className="md:hidden">
          <s aria-hidden className="mr-1.75 tracking-wider">
            A
          </s>
          Folga em dia de semana
        </li>
      )}
    </ul>
  );
}
