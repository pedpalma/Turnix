"use client";

import { useRef, useState } from "react";

import { useAccount } from "@/components/session-gate";
import { Button } from "@/components/ui/button";

import { AccountDialog, type Step } from "./account-dialog";
import { AccountList } from "./account-list";

export function Accounts() {
  const [step, setStep] = useState<Step | null>(null);
  const [open, setOpen] = useState(false);
  const openerRef = useRef<Element | null>(null);
  const addButtonRef = useRef<HTMLButtonElement>(null);
  const canEdit = useAccount().role === "ADMIN";

  function show(next: Step) {
    if (!open) {
      openerRef.current = document.activeElement;
    }
    setStep(next);
    setOpen(true);
  }

  return (
    <>
      <AccountList
        onSelect={show}
        action={
          canEdit && (
            <Button
              ref={addButtonRef}
              variant="link"
              onClick={() => show({ kind: "create" })}
            >
              Adicionar conta
            </Button>
          )
        }
      />
      <AccountDialog
        open={open}
        step={step}
        onStepChange={show}
        onClose={() => setOpen(false)}
        // Só depois da animação, para o conteúdo não sumir antes da janela.
        onClosed={() => setStep(null)}
        // O botão que abriu some da lista se a conta for desativada por outro admin.
        finalFocus={() =>
          openerRef.current?.isConnected ? true : addButtonRef.current
        }
      />
    </>
  );
}
