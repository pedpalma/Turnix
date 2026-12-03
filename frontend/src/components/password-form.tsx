"use client";

import { useState, type SubmitEvent } from "react";

import { useAccount } from "@/components/session-gate";
import { Button } from "@/components/ui/button";
import { fieldErrors, FormError } from "@/components/ui/form-error";
import { PasswordField } from "@/components/ui/password-field";
import { ApiError } from "@/lib/api";
import { useChangePassword } from "@/lib/session";

type PasswordFormProps = {
  /** Dispensada no primeiro acesso, porque a provisória acabou de ser digitada. */
  askCurrent?: boolean;
  submitLabel: string;
};

export function PasswordForm({ askCurrent, submitLabel }: PasswordFormProps) {
  const { username } = useAccount();
  const changePassword = useChangePassword();
  const [mismatch, setMismatch] = useState<ApiError | null>(null);
  const error = mismatch ?? changePassword.error;
  const fields = fieldErrors(error);

  function handleSubmit(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault();
    if (changePassword.isPending) {
      return;
    }
    const form = event.currentTarget;
    const data = new FormData(form);
    const newPassword = String(data.get("newPassword"));
    if (newPassword !== data.get("confirmation")) {
      changePassword.reset();
      setMismatch(
        new ApiError(0, {
          code: "VALIDATION_FAILED",
          detail: "Confira os campos destacados.",
          errors: { confirmation: "As duas senhas não são iguais." },
        }),
      );
      return;
    }
    setMismatch(null);
    changePassword.mutate(
      {
        currentPassword: askCurrent
          ? String(data.get("currentPassword"))
          : undefined,
        newPassword,
      },
      { onSuccess: () => form.reset() },
    );
  }

  return (
    <form noValidate onSubmit={handleSubmit}>
      {/* Para o gerenciador de senhas saber de qual conta é a senha nova. */}
      <input
        type="text"
        name="username"
        autoComplete="username"
        value={username}
        readOnly
        hidden
      />
      <div className="grid gap-4">
        {askCurrent && (
          <PasswordField
            label="Senha atual"
            name="currentPassword"
            autoComplete="current-password"
            error={fields.currentPassword}
          />
        )}
        <PasswordField
          label="Nova senha"
          name="newPassword"
          autoComplete="new-password"
          hint="Pelo menos 8 caracteres."
          error={fields.newPassword}
        />
        <PasswordField
          label="Repita a nova senha"
          name="confirmation"
          autoComplete="new-password"
          error={fields.confirmation}
        />
      </div>
      <FormError
        error={error}
        fields={[
          ...(askCurrent ? ["currentPassword"] : []),
          "newPassword",
          "confirmation",
        ]}
      />
      <div role="status" className="font-medium text-success">
        {changePassword.isSuccess && !mismatch && (
          <p className="mt-4">
            Senha trocada. Os outros aparelhos precisam entrar de novo.
          </p>
        )}
      </div>
      <Button type="submit" className="mt-6 w-full">
        {changePassword.isPending ? "Salvando…" : submitLabel}
      </Button>
    </form>
  );
}
