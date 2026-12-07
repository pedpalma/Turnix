"use client";

import type { ReactNode, SubmitEvent } from "react";

import { Button } from "@/components/ui/button";
import { DialogActions, DialogClose } from "@/components/ui/dialog";
import { FormError } from "@/components/ui/form-error";

type DialogFormProps = {
  error: Error | null;
  /** Campos do formulário, que já mostram a própria mensagem. */
  fields?: string[];
  isPending: boolean;
  submitLabel: string;
  pendingLabel: string;
  /** Foca a saída segura quando o formulário substitui outro conteúdo, na mesma janela. */
  focusCancel?: boolean;
  /** Enquanto falta algo para enviar. O botão continua no foco por teclado. */
  submitDisabled?: boolean;
  onSubmit: (data: FormData) => void;
  children: ReactNode;
};

/** Formulário de uma janela, com a mensagem geral de erro e os botões. */
export function DialogForm({
  error,
  fields,
  isPending,
  submitLabel,
  pendingLabel,
  focusCancel,
  submitDisabled,
  onSubmit,
  children,
}: DialogFormProps) {
  function handleSubmit(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!isPending && !submitDisabled) {
      onSubmit(new FormData(event.currentTarget));
    }
  }

  return (
    <form noValidate onSubmit={handleSubmit} className="mt-5">
      <div className="grid gap-4">{children}</div>
      <FormError error={error} fields={fields} />
      <DialogActions>
        <DialogClose
          render={<Button variant="secondary" autoFocus={focusCancel} />}
        >
          Cancelar
        </DialogClose>
        <Button type="submit" disabled={submitDisabled} focusableWhenDisabled>
          {isPending ? pendingLabel : submitLabel}
        </Button>
      </DialogActions>
    </form>
  );
}
