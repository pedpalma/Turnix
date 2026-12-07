"use client";

import { useEffect, useState, type ReactElement, type ReactNode } from "react";

import { Button } from "@/components/ui/button";
import { ChoiceGroup } from "@/components/ui/choice-group";
import {
  Dialog,
  DialogActions,
  DialogClose,
  DialogContent,
  DialogTrigger,
} from "@/components/ui/dialog";
import { DialogForm } from "@/components/ui/dialog-form";
import { useRequestSwap, useSwapOptions } from "@/lib/swaps";
import { capitalize, shortDate } from "@/lib/texts";

type RequestSwapProps = {
  /** Dia já escolhido, como o de "Trocar" em um dos próximos dias. */
  date?: string;
  /** O botão que abre a janela. */
  render: ReactElement;
  children: ReactNode;
  onRequested?: () => void;
};

/** Janela para pedir uma troca: o dia oferecido, o colega e o dia dele. */
export function RequestSwap({
  date,
  render,
  children,
  onRequested,
}: RequestSwapProps) {
  const [open, setOpen] = useState(false);
  // Sem isto, a janela reapareceria aberta na volta à página.
  useEffect(() => () => setOpen(false), []);
  return (
    <Dialog open={open} onOpenChange={setOpen}>
      <DialogTrigger render={render}>{children}</DialogTrigger>
      <DialogContent title="Pedir troca">
        <RequestForm
          initialDate={date}
          onRequested={() => {
            setOpen(false);
            onRequested?.();
          }}
        />
      </DialogContent>
    </Dialog>
  );
}

type RequestFormProps = { initialDate?: string; onRequested: () => void };

function RequestForm({ initialDate, onRequested }: RequestFormProps) {
  const offers = useSwapOptions(null);
  const [requesterDate, setRequesterDate] = useState(initialDate ?? null);
  const [colleagueId, setColleagueId] = useState<number | null>(null);
  const [colleagueDate, setColleagueDate] = useState<string | null>(null);
  const dates = offers.data?.dates ?? [];
  // O dia pode ter entrado em outra troca depois que a tela abriu.
  const date =
    requesterDate !== null && dates.includes(requesterDate)
      ? requesterDate
      : (dates[0] ?? null);
  const forDate = useSwapOptions(date, date !== null);
  const colleagues = forDate.data?.colleagues ?? [];
  const colleague =
    colleagues.find(({ employeeId }) => employeeId === colleagueId) ??
    colleagues[0];
  const chosenColleagueDate =
    colleague &&
    colleagueDate !== null &&
    colleague.dates.includes(colleagueDate)
      ? colleagueDate
      : (colleague?.dates[0] ?? null);
  const request = useRequestSwap();

  if (!offers.data) {
    return offers.isError ? (
      <Notice role="alert">
        Não foi possível falar com o servidor. Tente de novo em instantes.
      </Notice>
    ) : (
      <Notice role="status">Carregando…</Notice>
    );
  }
  if (dates.length === 0) {
    return (
      <Notice>
        Você não trabalha em nenhum fim de semana ou feriado que possa ser
        trocado nos meses publicados.
      </Notice>
    );
  }

  return (
    <DialogForm
      error={request.error}
      isPending={request.isPending}
      submitLabel="Pedir troca"
      pendingLabel="Pedindo…"
      submitDisabled={!colleague || chosenColleagueDate === null}
      onSubmit={() =>
        request.mutate(
          {
            colleagueId: colleague?.employeeId ?? null,
            requesterDate: date,
            colleagueDate: chosenColleagueDate,
          },
          { onSuccess: onRequested },
        )
      }
    >
      <ChoiceGroup
        legend="Você folga em"
        name="requester-date"
        value={date ?? undefined}
        options={dates.map((value) => ({ value, label: dateLabel(value) }))}
        onValueChange={setRequesterDate}
      />
      {colleague ? (
        <>
          <ChoiceGroup
            legend="Trocar com"
            name="colleague"
            value={String(colleague.employeeId)}
            options={colleagues.map(({ employeeId, name }) => ({
              value: String(employeeId),
              label: name,
            }))}
            onValueChange={(value) => setColleagueId(Number(value))}
          />
          <ChoiceGroup
            legend="E trabalha em"
            name="colleague-date"
            value={chosenColleagueDate ?? undefined}
            options={colleague.dates.map((value) => ({
              value,
              label: dateLabel(value),
            }))}
            onValueChange={setColleagueDate}
          />
        </>
      ) : forDate.isError ? (
        <p role="alert">
          Não foi possível falar com o servidor. Tente de novo em instantes.
        </p>
      ) : forDate.data ? (
        <p className="text-muted-foreground">
          Ninguém de folga neste dia tem um fim de semana ou feriado para trocar
          com você.
        </p>
      ) : (
        <p role="status" className="text-muted-foreground">
          Carregando colegas…
        </p>
      )}
    </DialogForm>
  );
}

function Notice({
  role,
  children,
}: {
  role?: "alert" | "status";
  children: ReactNode;
}) {
  return (
    <>
      <p role={role} className="mt-5 text-muted-foreground">
        {children}
      </p>
      <DialogActions>
        <DialogClose render={<Button variant="secondary" />}>
          Fechar
        </DialogClose>
      </DialogActions>
    </>
  );
}

/** "Sáb, 19 dez" */
function dateLabel(date: string) {
  return capitalize(shortDate(date));
}
