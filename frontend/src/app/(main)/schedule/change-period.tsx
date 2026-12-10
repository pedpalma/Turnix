"use client";

import { useEffect, useState } from "react";

import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogTrigger } from "@/components/ui/dialog";
import { DialogForm } from "@/components/ui/dialog-form";
import { Field } from "@/components/ui/field";
import { fieldErrors } from "@/components/ui/form-error";
import { SelectRow } from "@/components/ui/select";
import { Warnings } from "@/components/ui/warnings";
import { addDays, formatMonth, nextDay } from "@/lib/dates";
import {
  useChangePeriod,
  useDaysOf,
  type Day,
  type PeriodStatus,
  type Person,
} from "@/lib/months";
import { isSpecial, joinNames, weekdayIndex } from "@/lib/schedule";
import { weekdays } from "@/lib/schedule-rules";
import { describeEmpty, describeOnCallAway, emptyDates } from "@/lib/warnings";

type ChangePeriodProps = {
  /** Meses já criados, em ordem. */
  months: string[];
  people: Person[];
  defaultPerson: number | null;
  defaultDate: string;
  today: string;
};

export function ChangePeriod(props: ChangePeriodProps) {
  const [open, setOpen] = useState(false);
  // Sem isto, a janela reapareceria aberta na volta à página.
  useEffect(() => () => setOpen(false), []);
  if (props.people.length === 0) {
    return null;
  }
  return (
    <Dialog open={open} onOpenChange={setOpen} disablePointerDismissal>
      <DialogTrigger render={<Button />}>Lançar férias</DialogTrigger>
      <DialogContent title="Lançar férias ou ausência">
        <PeriodForm {...props} onSaved={() => setOpen(false)} />
      </DialogContent>
    </Dialog>
  );
}

function PeriodForm({
  months,
  people,
  defaultPerson,
  defaultDate,
  today,
  onSaved,
}: ChangePeriodProps & { onSaved: () => void }) {
  const min = `${months[0]}-01`;
  const lastCreated = lastDayOf(months.at(-1)!);
  const [employeeId, setEmployeeId] = useState(
    defaultPerson ?? people[0].employeeId,
  );
  const [status, setStatus] = useState<PeriodStatus>("VACATION");
  const [firstDate, setFirstDate] = useState(defaultDate);
  const [lastDate, setLastDate] = useState(() => {
    const week = addDays(defaultDate, 6);
    return week < lastCreated ? week : lastCreated;
  });
  // Férias e ausências criam os meses que faltam, até o fim do próximo ano.
  const max =
    status === "STANDARD"
      ? lastCreated
      : `${Number(today.slice(0, 4)) + 1}-12-31`;
  const missingMonths =
    lastDate <= max && firstDate <= lastDate
      ? monthsBetween(lastCreated, lastDate)
      : [];
  const change = useChangePeriod();
  const fields = fieldErrors(change.error);

  const { days, isPending, isError } = useDaysOf(
    firstDate && lastDate
      ? months.filter(
          (month) =>
            month >= firstDate.slice(0, 7) && month <= lastDate.slice(0, 7),
        )
      : [],
  );

  return (
    <DialogForm
      error={change.error}
      fields={["firstDate", "lastDate"]}
      isPending={change.isPending}
      submitLabel={status === "STANDARD" ? "Voltar ao padrão" : "Lançar"}
      pendingLabel="Salvando…"
      onSubmit={() =>
        change.mutate(
          {
            employeeId,
            status,
            firstDate: firstDate || null,
            lastDate: lastDate || null,
          },
          { onSuccess: onSaved },
        )
      }
    >
      <div className="grid gap-2">
        <SelectRow
          label="Pessoa"
          value={employeeId}
          onChange={({ target }) => setEmployeeId(Number(target.value))}
        >
          {people.map((person) => (
            <option key={person.employeeId} value={person.employeeId}>
              {person.name}
            </option>
          ))}
        </SelectRow>
        <SelectRow
          label="Situação"
          value={status}
          onChange={({ target }) => setStatus(target.value as PeriodStatus)}
        >
          <option value="VACATION">Férias</option>
          <option value="ABSENCE">Ausência</option>
          <option value="STANDARD">Voltar ao padrão</option>
        </SelectRow>
      </div>
      {status === "STANDARD" && (
        <p className="text-muted-foreground">
          Trabalho de segunda a sexta, e folga nos fins de semana e feriados.
        </p>
      )}
      <div className="grid gap-4 md:grid-cols-2">
        <Field
          label="De"
          name="firstDate"
          type="date"
          min={min}
          max={max}
          value={firstDate}
          onChange={({ target }) => setFirstDate(target.value)}
          error={fields.firstDate}
        />
        <Field
          label="Até"
          name="lastDate"
          type="date"
          min={min}
          max={max}
          value={lastDate}
          onChange={({ target }) => setLastDate(target.value)}
          error={fields.lastDate}
        />
      </div>
      <div role="status">
        {missingMonths.length > 0 && (
          <p className="text-muted-foreground">
            {describeMissing(missingMonths)}
          </p>
        )}
      </div>
      <Warnings
        check={isError ? "failed" : isPending ? "pending" : "done"}
        messages={warningsFor(
          days.filter(({ date }) => date >= firstDate && date <= lastDate),
          employeeId,
          status,
          people,
        )}
      />
    </DialogForm>
  );
}

/** Só o que esta mudança causa: os dias que já estavam sem ninguém não entram. */
function warningsFor(
  days: Day[],
  employeeId: number,
  status: PeriodStatus,
  people: Person[],
) {
  const fixedDayOff =
    people.find((person) => person.employeeId === employeeId)?.fixedDayOff ??
    null;
  const isOff = (day: Day) =>
    isSpecial(day) ||
    (fixedDayOff !== null &&
      weekdayIndex(day.date) === weekdays.indexOf(fixedDayOff));
  const changed = days.map((day) => ({
    ...day,
    assignments: day.assignments.map((assignment) =>
      assignment.employeeId === employeeId
        ? {
            employeeId,
            status:
              status !== "STANDARD" ? status : isOff(day) ? "OFF" : "WORK",
          }
        : assignment,
    ) as Day["assignments"],
  }));
  const alreadyEmpty = new Set(emptyDates(days));
  const name =
    people.find((person) => person.employeeId === employeeId)?.name ?? "";
  return [
    ...describeEmpty(
      emptyDates(changed).filter((date) => !alreadyEmpty.has(date)),
    ),
    ...describeOnCallAway(
      changed.filter((day) => day.onCallEmployeeId === employeeId),
      () => name,
    ),
  ];
}

/** Meses depois do que tem a primeira data, até o da segunda. */
function monthsBetween(first: string, last: string) {
  const months: string[] = [];
  let date = nextDay(first);
  while (date <= last) {
    months.push(date.slice(0, 7));
    date = nextDay(lastDayOf(date.slice(0, 7)));
  }
  return months;
}

function describeMissing(months: string[]) {
  const names = joinNames(months.map(formatMonth));
  const text =
    months.length === 1
      ? "ainda não existe e será criado em rascunho."
      : "ainda não existem e serão criados em rascunho.";
  return `${names[0].toUpperCase()}${names.slice(1)} ${text}`;
}

function lastDayOf(month: string) {
  const [year, number] = month.split("-").map(Number);
  return new Date(Date.UTC(year, number, 0)).toISOString().slice(0, 10);
}
