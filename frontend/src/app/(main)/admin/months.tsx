"use client";

import { useRef, useState, type RefObject } from "react";

import { Loading, LoadError } from "@/components/loading";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Dialog, DialogContent } from "@/components/ui/dialog";
import { DialogForm } from "@/components/ui/dialog-form";
import { FormError } from "@/components/ui/form-error";
import { Panel } from "@/components/ui/panel";
import { formatMonth } from "@/lib/dates";
import { useFocusFallback } from "@/lib/focus-fallback";
import {
  useCreateMonth,
  useMonths,
  usePublishMonth,
  type Month,
} from "@/lib/months";

export function Months() {
  const { data, errorUpdateCount, isFetching, refetch } = useMonths();
  const headingRef = useRef<HTMLHeadingElement>(null);

  return (
    <Panel>
      <h2 ref={headingRef} tabIndex={-1} className="flex min-h-10 items-center">
        Meses
      </h2>
      {data ? (
        <MonthsEditor {...data} headingRef={headingRef} />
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

type MonthsEditorProps = {
  months: Month[];
  creatable: string[];
  headingRef: RefObject<HTMLElement | null>;
};

function MonthsEditor({ months, creatable, headingRef }: MonthsEditorProps) {
  const focusFallback = useFocusFallback(headingRef);
  const create = useCreateMonth();
  const [publishing, setPublishing] = useState<string | null>(null);
  const [open, setOpen] = useState(false);
  const openerRef = useRef<HTMLElement | null>(null);
  const firstDraft = months.findIndex(({ status }) => status === "DRAFT");
  // Dos publicados, só o último interessa para montar os próximos.
  const visible = months.slice(
    Math.max(0, (firstDraft < 0 ? months.length : firstDraft) - 1),
  );

  return (
    <div {...focusFallback}>
      <p className="text-muted-foreground">
        Um mês novo já vem com trabalho de segunda a sexta, folga nos fins de
        semana e feriados, e o plantão. A equipe só o vê depois da publicação.
      </p>
      <FormError error={create.error} />
      {months.length === 0 ? (
        <p className="mt-4">
          Nenhum mês foi criado ainda. Comece pelo atual ou pelo próximo: depois
          do primeiro, só dá para criar os seguintes.
        </p>
      ) : (
        <ul className="mt-2 divide-y">
          {visible.map(({ month, status }) => (
            <li
              key={month}
              className="flex min-h-16 flex-wrap items-center gap-x-4 gap-y-1 py-3"
            >
              <p className="min-w-0 flex-1 font-semibold first-letter:uppercase">
                {formatMonth(month)}
              </p>
              {status === "DRAFT" ? (
                <Badge tone="warning">Rascunho</Badge>
              ) : (
                <Badge tone="success">Publicado</Badge>
              )}
              {month === months[firstDraft]?.month && (
                <Button
                  variant="link"
                  onClick={(event) => {
                    openerRef.current = event.currentTarget;
                    setPublishing(month);
                    setOpen(true);
                  }}
                >
                  Publicar<span className="sr-only"> {formatMonth(month)}</span>
                </Button>
              )}
            </li>
          ))}
        </ul>
      )}
      {creatable.length > 0 && (
        <div className="mt-3.5 flex flex-wrap gap-2.5">
          {creatable.map((month) => (
            <Button
              key={month}
              variant="secondary"
              onClick={() => {
                if (!create.isPending) {
                  create.mutate(month);
                }
              }}
            >
              {create.isPending && create.variables === month
                ? "Criando…"
                : `Criar ${formatMonth(month)}`}
            </Button>
          ))}
        </div>
      )}
      <Dialog
        open={open}
        onOpenChange={setOpen}
        onOpenChangeComplete={(isOpen) => {
          // Só depois da animação, para o conteúdo não sumir antes da janela.
          if (!isOpen) {
            setPublishing(null);
          }
        }}
      >
        {publishing && (
          <DialogContent
            title={`Publicar ${formatMonth(publishing)}?`}
            // O botão que abriu some da lista com a publicação.
            finalFocus={() =>
              openerRef.current?.isConnected ? true : headingRef.current
            }
          >
            <PublishForm
              month={publishing}
              onPublished={() => setOpen(false)}
            />
          </DialogContent>
        )}
      </Dialog>
    </div>
  );
}

type PublishFormProps = { month: string; onPublished: () => void };

function PublishForm({ month, onPublished }: PublishFormProps) {
  const publish = usePublishMonth();
  return (
    <DialogForm
      error={publish.error}
      isPending={publish.isPending}
      submitLabel="Publicar"
      pendingLabel="Publicando…"
      onSubmit={() => publish.mutate(month, { onSuccess: onPublished })}
    >
      <p className="text-muted-foreground">
        A equipe passa a ver o mês, e ele não volta a ser rascunho. Mudanças
        feitas depois aparecem na hora.
      </p>
    </DialogForm>
  );
}
