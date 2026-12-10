"use client";

import { Pencil } from "lucide-react";
import { useEffect, useState } from "react";

import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogTrigger } from "@/components/ui/dialog";
import { DialogForm } from "@/components/ui/dialog-form";
import { Field } from "@/components/ui/field";
import { fieldErrors } from "@/components/ui/form-error";
import { SelectRow } from "@/components/ui/select";
import { Warnings } from "@/components/ui/warnings";
import { ApiError } from "@/lib/api";
import { formatDay, formatWeekday } from "@/lib/dates";
import {
  useChangeDay,
  type AssignmentStatus,
  type Day,
  type MonthDetails,
} from "@/lib/months";
import { nameFinder } from "@/lib/schedule";
import {
  describeEmpty,
  describeMissingWeekdaysOff,
  describeOnCallAway,
  emptyDates,
  newMissingWeekdaysOff,
} from "@/lib/warnings";

const statusOptions: [AssignmentStatus, string][] = [
  ["WORK", "Trabalha"],
  ["OFF", "Folga"],
  ["VACATION", "Férias"],
  ["ABSENCE", "Ausência"],
];

type EditDayProps = { month: MonthDetails; day: Day };

export function EditDay({ month, day }: EditDayProps) {
  const [open, setOpen] = useState(false);
  // Sem isto, a janela reapareceria aberta na volta à página.
  useEffect(() => () => setOpen(false), []);
  const title = `${formatWeekday(day.date)}, ${formatDay(day.date)}`;
  return (
    <Dialog open={open} onOpenChange={setOpen} disablePointerDismissal>
      <DialogTrigger
        render={
          <Button
            variant="icon"
            aria-label={`Editar ${formatDay(day.date)}`}
            className="size-15 text-foreground"
          />
        }
      >
        <Pencil aria-hidden className="size-5.5" />
      </DialogTrigger>
      <DialogContent title={title[0].toUpperCase() + title.slice(1)}>
        <EditForm month={month} day={day} onSaved={() => setOpen(false)} />
      </DialogContent>
    </Dialog>
  );
}

function EditForm({
  month,
  day,
  onSaved,
}: EditDayProps & { onSaved: () => void }) {
  // O dia como estava ao abrir: uma atualização por trás não pode trocar o que está sendo editado.
  const [original, setOriginal] = useState(day);
  const [edited, setEdited] = useState(day);
  const { change, latest } = useChangeDay();
  const nameOf = nameFinder(month, null);
  const { date, version, assignments, onCallEmployeeId } = edited;
  const fields = fieldErrors(change.error);

  // Quem está de plantão pode não fazer parte da equipe no dia.
  const onCallOptions = new Set(
    assignments.map(({ employeeId }) => employeeId),
  );
  if (original.onCallEmployeeId !== null) {
    onCallOptions.add(original.onCallEmployeeId);
  }

  function handleError(error: Error) {
    const current =
      error instanceof ApiError && error.code === "DAY_CHANGED"
        ? latest(date)
        : undefined;
    // Se a escala não recarregou, ainda é o dia antigo, e o que foi escolhido continua na tela.
    if (current && current.version !== version) {
      setOriginal(current);
      setEdited(current);
    }
  }

  return (
    <DialogForm
      error={change.error}
      fields={["note"]}
      isPending={change.isPending}
      submitLabel="Salvar"
      pendingLabel="Salvando…"
      onSubmit={(data) =>
        change.mutate(
          {
            date,
            version,
            assignments,
            onCallEmployeeId,
            note: String(data.get("note")),
          },
          { onSuccess: onSaved, onError: handleError },
        )
      }
    >
      {assignments.length > 0 && (
        <div className="grid gap-2">
          {assignments.map(({ employeeId, status }) => (
            <SelectRow
              key={employeeId}
              label={nameOf(employeeId)}
              value={status}
              onChange={({ target }) =>
                setEdited({
                  ...edited,
                  assignments: assignments.map((assignment) =>
                    assignment.employeeId === employeeId
                      ? {
                          employeeId,
                          status: target.value as AssignmentStatus,
                        }
                      : assignment,
                  ),
                })
              }
            >
              {statusOptions.map(([value, label]) => (
                <option key={value} value={value}>
                  {label}
                </option>
              ))}
            </SelectRow>
          ))}
        </div>
      )}
      <SelectRow
        label="Plantão"
        value={onCallEmployeeId ?? ""}
        onChange={({ target }) =>
          setEdited({
            ...edited,
            onCallEmployeeId: target.value ? Number(target.value) : null,
          })
        }
      >
        <option value="">Ninguém</option>
        {[...onCallOptions].map((employeeId) => (
          <option key={employeeId} value={employeeId}>
            {nameOf(employeeId)}
          </option>
        ))}
      </SelectRow>
      <Field
        key={version}
        label="Observação"
        name="note"
        defaultValue={original.note ?? ""}
        maxLength={80}
        autoComplete="off"
        hint="Toda a equipe vê. Não escreva o motivo de uma ausência."
        error={fields.note}
      />
      <Warnings
        messages={[
          ...describeEmpty(emptyDates([edited])),
          ...describeOnCallAway([edited], nameOf),
          ...describeMissingWeekdaysOff(
            newMissingWeekdaysOff(
              month.days,
              month.days.map((other) =>
                other.date === edited.date ? edited : other,
              ),
              month.people,
            ),
            nameOf,
          ),
        ]}
      />
    </DialogForm>
  );
}
