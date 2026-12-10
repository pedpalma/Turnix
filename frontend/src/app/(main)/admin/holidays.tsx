"use client";

import { cn } from "cn";
import { useRef, useState, type RefObject } from "react";

import { Loading, LoadError } from "@/components/loading";
import { useAccount } from "@/components/session-gate";
import { Button } from "@/components/ui/button";
import { ChoiceGroup } from "@/components/ui/choice-group";
import { Dialog, DialogContent, DialogTrigger } from "@/components/ui/dialog";
import { DialogForm } from "@/components/ui/dialog-form";
import { Field } from "@/components/ui/field";
import { fieldErrors, FormError } from "@/components/ui/form-error";
import { Panel } from "@/components/ui/panel";
import {
  formatDay,
  formatShortMonth,
  formatWeekday,
  nextDay,
} from "@/lib/dates";
import { useFocusFallback } from "@/lib/focus-fallback";
import {
  useAddHoliday,
  useHolidays,
  useRemoveHoliday,
  type Holiday,
} from "@/lib/holidays";
import { useToday } from "@/lib/today";

export function Holidays() {
  const today = useToday();
  return today && <HolidaysPanel today={today} />;
}

function HolidaysPanel({ today }: { today: string }) {
  const currentYear = Number(today.slice(0, 4));
  const [chosenYear, setYear] = useState(currentYear);
  // O ano pode virar com a tela aberta.
  const year = Math.max(chosenYear, currentYear);
  const [adding, setAdding] = useState(false);
  const canEdit = useAccount().role === "ADMIN";
  const headingRef = useRef<HTMLHeadingElement>(null);

  return (
    <Panel>
      <div className="flex items-center justify-between gap-3">
        <h2 ref={headingRef} tabIndex={-1}>
          Feriados
        </h2>
        {canEdit && (
          <Dialog
            open={adding}
            onOpenChange={setAdding}
            disablePointerDismissal
          >
            <DialogTrigger render={<Button variant="link" />}>
              Adicionar feriado
            </DialogTrigger>
            <DialogContent title="Adicionar feriado">
              <AddForm
                today={today}
                onAdded={({ date }) => {
                  setYear(Number(date.slice(0, 4)));
                  setAdding(false);
                }}
              />
            </DialogContent>
          </Dialog>
        )}
      </div>
      <ChoiceGroup
        legend="Ano"
        hideLegend
        name="holidays-year"
        value={String(year)}
        options={[currentYear, currentYear + 1].map((option) => ({
          value: String(option),
          label: String(option),
        }))}
        onValueChange={(value) => setYear(Number(value))}
      />
      <HolidayList
        key={year}
        year={year}
        today={today}
        headingRef={headingRef}
      />
    </Panel>
  );
}

type HolidayListProps = {
  year: number;
  today: string;
  headingRef: RefObject<HTMLElement | null>;
};

function HolidayList({ year, today, headingRef }: HolidayListProps) {
  const {
    data: holidays,
    errorUpdateCount,
    isFetching,
    refetch,
  } = useHolidays(year);
  const remove = useRemoveHoliday();
  const canEdit = useAccount().role === "ADMIN";
  const focusFallback = useFocusFallback(headingRef);

  if (!holidays) {
    return errorUpdateCount > 0 ? (
      <LoadError
        isRetrying={isFetching}
        onRetry={() => refetch({ cancelRefetch: false })}
      />
    ) : (
      <Loading />
    );
  }

  return (
    <div {...focusFallback}>
      <FormError error={remove.error} />
      <ul className="mt-2 divide-y">
        {holidays.map((holiday) => {
          const { date, name, source, removable } = holiday;
          const isRemoving = remove.isPending && remove.variables.date === date;
          return (
            <li
              key={date}
              className={cn(
                "flex flex-wrap items-center gap-x-4 py-3",
                date < today && "text-muted-foreground",
              )}
            >
              <span
                aria-hidden
                className="grid size-12 shrink-0 place-content-center rounded-2xl bg-muted text-center text-sm leading-tight"
              >
                <b className="text-base font-semibold">
                  {Number(date.slice(8))}
                </b>
                {formatShortMonth(date)}
              </span>
              <div className="min-w-0 flex-1">
                <p className="font-semibold break-words">{name}</p>
                <p className="text-muted-foreground">
                  <span className="sr-only">{formatDay(date)}, </span>
                  <span className="inline-block first-letter:uppercase">
                    {formatWeekday(date)}
                  </span>
                  {source === "NATIONAL" && ", nacional"}
                </p>
              </div>
              {canEdit && removable && (
                <Button
                  variant="link"
                  onClick={() => {
                    if (!remove.isPending) {
                      remove.mutate(holiday);
                    }
                  }}
                >
                  {isRemoving ? "Removendo…" : "Remover"}
                  <span className="sr-only"> {name}</span>
                </Button>
              )}
            </li>
          );
        })}
      </ul>
    </div>
  );
}

type AddFormProps = { today: string; onAdded: (holiday: Holiday) => void };

function AddForm({ today, onAdded }: AddFormProps) {
  const add = useAddHoliday();
  const fields = fieldErrors(add.error);
  return (
    <DialogForm
      error={add.error}
      fields={["name", "date"]}
      isPending={add.isPending}
      submitLabel="Adicionar"
      pendingLabel="Adicionando…"
      onSubmit={(data) =>
        add.mutate(
          { name: String(data.get("name")), date: String(data.get("date")) },
          { onSuccess: onAdded },
        )
      }
    >
      <Field
        label="Nome"
        name="name"
        hint="Os nacionais já estão na lista."
        autoComplete="off"
        error={fields.name}
      />
      <Field
        label="Data"
        name="date"
        type="date"
        hint="Em dia de semana, quem trabalharia passa a ter folga."
        min={nextDay(today)}
        max={`${Number(today.slice(0, 4)) + 1}-12-31`}
        error={fields.date}
      />
    </DialogForm>
  );
}
