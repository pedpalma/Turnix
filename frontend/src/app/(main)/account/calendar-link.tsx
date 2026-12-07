"use client";

import { useRef, useState } from "react";

import { useAccount } from "@/components/session-gate";

import { Loading, LoadError } from "@/components/loading";
import { Button, buttonVariants } from "@/components/ui/button";
import { Dialog, DialogContent } from "@/components/ui/dialog";
import { DialogForm } from "@/components/ui/dialog-form";
import { FormError } from "@/components/ui/form-error";
import { Panel } from "@/components/ui/panel";
import { notify } from "@/components/ui/toast";
import {
  calendarUrl,
  subscribeUrl,
  useCalendarLink,
  useRenewCalendarLink,
} from "@/lib/calendar";

/** Link para ver a própria escala no calendário do celular ou do computador. Só para funcionários. */
export function CalendarLink() {
  return useAccount().role === "EMPLOYEE" ? <CalendarLinkPanel /> : null;
}

function CalendarLinkPanel() {
  const link = useCalendarLink();
  const renew = useRenewCalendarLink();
  const [confirming, setConfirming] = useState(false);
  const urlRef = useRef<HTMLInputElement>(null);
  const path = link.data?.path ?? null;

  async function copy() {
    if (!path) {
      return;
    }
    try {
      await navigator.clipboard.writeText(calendarUrl(path));
      notify("Link copiado.");
    } catch {
      urlRef.current?.select();
      notify(
        "Não foi possível copiar. O link ficou selecionado para você copiar.",
      );
    }
  }

  return (
    <Panel aria-labelledby="calendar-link-title">
      <h2 id="calendar-link-title">Escala no seu calendário</h2>
      <p className="mt-1.5 text-muted-foreground">
        Veja seus fins de semana e feriados de trabalho, folgas, férias e
        plantões no Google Agenda ou no calendário do iPhone. O link mostra só a
        sua escala, e quem o tiver pode vê-la.
      </p>
      {link.data ? (
        path ? (
          <>
            <label
              htmlFor="calendar-url"
              className="mt-4 mb-1.5 block font-medium"
            >
              Link do calendário
            </label>
            <input
              ref={urlRef}
              id="calendar-url"
              readOnly
              value={calendarUrl(path)}
              onFocus={(event) => event.currentTarget.select()}
              className="h-12.5 w-full truncate rounded-[15px] border border-input bg-card px-4 text-muted-foreground"
            />
            <div className="mt-4 flex flex-wrap gap-2.5">
              <Button onClick={copy}>Copiar link</Button>
              <a
                href={subscribeUrl(path)}
                className={buttonVariants({ variant: "secondary" })}
              >
                Abrir no calendário
              </a>
            </div>
            <p className="mt-4 text-sm text-muted-foreground">
              No Google Agenda, no computador: em Outras agendas, escolha Do URL
              e cole o link. No iPhone, toque em Abrir no calendário. Os
              calendários buscam as mudanças sozinhos, mas podem levar algumas
              horas.
            </p>
            <Button
              variant="link"
              className="mt-2"
              onClick={() => setConfirming(true)}
            >
              Gerar outro link
            </Button>
          </>
        ) : (
          <>
            <Button
              className="mt-4"
              onClick={() => renew.mutate()}
              disabled={renew.isPending}
            >
              {renew.isPending ? "Criando…" : "Criar link"}
            </Button>
            <FormError error={renew.isPending ? null : renew.error} />
          </>
        )
      ) : link.isError ? (
        <LoadError
          isRetrying={link.isFetching}
          onRetry={() => void link.refetch()}
        />
      ) : (
        <Loading />
      )}
      <Dialog
        open={confirming}
        onOpenChange={(open) => {
          setConfirming(open);
          renew.reset();
        }}
      >
        <DialogContent title="Gerar outro link?">
          <DialogForm
            error={renew.error}
            isPending={renew.isPending}
            submitLabel="Gerar link"
            pendingLabel="Gerando…"
            onSubmit={() =>
              renew.mutate(undefined, {
                onSuccess: () => {
                  setConfirming(false);
                  notify("Link novo gerado. Use-o no lugar do anterior.");
                },
              })
            }
          >
            <p className="text-muted-foreground">
              O link atual deixa de funcionar, e os calendários que o usam param
              de receber a escala. Faça isso se o link chegou a quem não devia.
            </p>
          </DialogForm>
        </DialogContent>
      </Dialog>
    </Panel>
  );
}
