"use client";

import { useEffect, useState } from "react";

import { Loading, LoadError } from "@/components/loading";
import { useAccount } from "@/components/session-gate";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogTrigger } from "@/components/ui/dialog";
import { DialogForm } from "@/components/ui/dialog-form";
import { Panel } from "@/components/ui/panel";
import { useAccounts } from "@/lib/accounts";
import {
  useChangeScheduleRules,
  useScheduleRules,
  weekdayNames,
} from "@/lib/schedule-rules";
import { capitalize } from "@/lib/texts";

/** Liga e desliga a folga fixa e mostra o dia de cada pessoa. */
export function FixedDaysOff() {
  const { data, errorUpdateCount, isFetching, refetch } = useScheduleRules();
  const canEdit = useAccount().role === "ADMIN";

  return (
    <Panel aria-labelledby="fixed-days-off-title">
      <div className="flex min-h-10 items-center justify-between gap-3">
        <h2 id="fixed-days-off-title">Folga fixa</h2>
        {data && (
          <Badge tone={data.fixedDaysOff ? "success" : "neutral"}>
            {data.fixedDaysOff ? "Ligada" : "Desligada"}
          </Badge>
        )}
      </div>
      <p className="text-muted-foreground">
        Cada pessoa pode ter um dia de folga fixo, de segunda a sexta, escolhido
        pelo admin na conta dela. Com a folga fixa ligada, os meses novos já
        saem com esse dia de folga. Feriado não substitui a folga fixa.
      </p>
      {data ? (
        <>
          <People />
          {canEdit && <ChangeRule enabled={data.fixedDaysOff} />}
        </>
      ) : errorUpdateCount > 0 ? (
        <LoadError
          isRetrying={isFetching}
          onRetry={() => refetch({ cancelRefetch: false })}
        />
      ) : (
        <Loading />
      )}
    </Panel>
  );
}

function People() {
  const { data: accounts } = useAccounts();
  const people = (accounts ?? []).filter(
    ({ active, role }) => active && role === "EMPLOYEE",
  );
  if (people.length === 0) {
    return null;
  }
  return (
    <dl className="mt-2 divide-y">
      {people.map(({ id, name, fixedDayOff }) => (
        <div
          key={id}
          className="flex flex-wrap items-center justify-between gap-x-4 py-2.5"
        >
          <dt className="min-w-0 font-semibold wrap-anywhere">{name}</dt>
          <dd className={fixedDayOff === null ? "text-muted-foreground" : ""}>
            {fixedDayOff === null
              ? "Sem folga fixa"
              : capitalize(weekdayNames[fixedDayOff])}
          </dd>
        </div>
      ))}
    </dl>
  );
}

function ChangeRule({ enabled }: { enabled: boolean }) {
  const [open, setOpen] = useState(false);
  // Sem isto, a janela reapareceria aberta na volta à página.
  useEffect(() => () => setOpen(false), []);
  const change = useChangeScheduleRules();
  const action = enabled ? "Desligar" : "Ligar";

  return (
    <Dialog
      open={open}
      onOpenChange={(nextOpen) => {
        setOpen(nextOpen);
        if (nextOpen && !change.isPending) {
          change.reset();
        }
      }}
    >
      <DialogTrigger render={<Button variant="secondary" className="mt-3.5" />}>
        {action} folga fixa
      </DialogTrigger>
      <DialogContent title={`${action} a folga fixa?`}>
        <DialogForm
          error={change.error}
          isPending={change.isPending}
          submitLabel={action}
          pendingLabel={enabled ? "Desligando…" : "Ligando…"}
          onSubmit={() =>
            change.mutate(
              { fixedDaysOff: !enabled },
              { onSuccess: () => setOpen(false) },
            )
          }
        >
          <p className="text-muted-foreground">
            {enabled
              ? "Nos rascunhos, a partir de hoje, o dia de folga fixa de cada pessoa volta a ser de trabalho. Os meses novos saem sem ele."
              : "Nos rascunhos, a partir de hoje, o dia de folga fixa de cada pessoa passa a ser de folga. Os meses novos já saem com ele."}{" "}
            Os dias mudados à mão ficam como estão. Os meses publicados não
            mudam: se precisar, ajuste os dias na Escala.
          </p>
        </DialogForm>
      </DialogContent>
    </Dialog>
  );
}
