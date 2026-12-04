"use client";

import { useEffect, useRef } from "react";

import { ApiError } from "@/lib/api";

type FormErrorProps = {
  error: Error | null;
  /** Campos do formulário, que já mostram a própria mensagem. */
  fields?: string[];
};

/** Mensagem geral de um formulário. Quando o erro é de campos, o foco vai para o primeiro; senão, a tela rola até ela. */
export function FormError({ error, fields = [] }: FormErrorProps) {
  const ref = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!error) {
      return;
    }
    const invalid = ref.current
      ?.closest("form")
      ?.querySelector<HTMLElement>('[aria-invalid="true"]');
    if (invalid) {
      invalid.focus();
    } else {
      ref.current?.scrollIntoView({ block: "nearest" });
    }
  }, [error]);

  const message = error && generalMessage(error, fields);
  return (
    <div
      ref={ref}
      role="alert"
      className="scroll-my-28 font-medium text-danger"
    >
      {message && <p className="mt-4">{message}</p>}
    </div>
  );
}

function generalMessage(error: Error, fields: string[]) {
  const errors = Object.entries(fieldErrors(error));
  if (errors.length === 0) {
    return error.message;
  }
  return errors
    .filter(([field]) => !fields.includes(field))
    .map(([, message]) => message)
    .join(" ");
}

export function fieldErrors(error: Error | null): Record<string, string> {
  return error instanceof ApiError ? error.fields : {};
}
