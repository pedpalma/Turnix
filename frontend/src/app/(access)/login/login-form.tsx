"use client";

import type { SubmitEvent } from "react";

import { Button } from "@/components/ui/button";
import { Field } from "@/components/ui/field";
import { fieldErrors, FormError } from "@/components/ui/form-error";
import { PasswordField } from "@/components/ui/password-field";
import { useLogin } from "@/lib/session";

export function LoginForm() {
  const login = useLogin();
  const fields = fieldErrors(login.error);

  function handleSubmit(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault();
    if (login.isPending) {
      return;
    }
    const data = new FormData(event.currentTarget);
    login.mutate({
      username: String(data.get("username")),
      password: String(data.get("password")),
    });
  }

  return (
    <form noValidate onSubmit={handleSubmit} className="mt-6">
      <div className="grid gap-4">
        <Field
          label="Usuário"
          name="username"
          placeholder="nome.sobrenome"
          autoComplete="username"
          autoCapitalize="none"
          autoCorrect="off"
          spellCheck={false}
          error={fields.username}
        />
        <PasswordField
          label="Senha"
          name="password"
          autoComplete="current-password"
          error={fields.password}
        />
      </div>
      <FormError error={login.error} fields={["username", "password"]} />
      <Button type="submit" className="mt-6 min-h-13 w-full">
        {login.isPending ? "Entrando…" : "Entrar"}
      </Button>
    </form>
  );
}
