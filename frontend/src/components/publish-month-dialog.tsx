"use client";

import type { RefObject } from "react";

import { Dialog, DialogContent } from "@/components/ui/dialog";
import { DialogForm } from "@/components/ui/dialog-form";
import { formatMonth } from "@/lib/dates";
import { usePublishMonth } from "@/lib/months";

type PublishMonthDialogProps = {
  month: string;
  open: boolean;
  onOpenChange: (open: boolean) => void;
  openerRef: RefObject<HTMLElement | null>;
  /** Recebe o foco quando o botão que abriu some da tela com a publicação. */
  fallbackRef: RefObject<HTMLElement | null>;
};

export function PublishMonthDialog({
  month,
  open,
  onOpenChange,
  openerRef,
  fallbackRef,
}: PublishMonthDialogProps) {
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent
        title={`Publicar ${formatMonth(month)}?`}
        finalFocus={() =>
          openerRef.current?.isConnected
            ? openerRef.current
            : fallbackRef.current
        }
      >
        <PublishForm month={month} onPublished={() => onOpenChange(false)} />
      </DialogContent>
    </Dialog>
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
