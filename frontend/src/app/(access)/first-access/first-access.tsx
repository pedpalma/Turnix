"use client";

import { LogoutButton } from "@/components/logout-button";
import { PasswordForm } from "@/components/password-form";
import { useAccount } from "@/components/session-gate";

export function FirstAccess() {
  const { username } = useAccount();
  return (
    <div className="mx-auto w-full max-w-100">
      <h1>Crie sua senha</h1>
      <p className="mt-2 mb-6 text-muted-foreground">
        Você entrou como <span className="break-words">{username}</span> com uma
        senha provisória. Escolha a sua para continuar.
      </p>
      <PasswordForm submitLabel="Salvar e entrar" />
      <LogoutButton variant="link" className="mt-2.5 w-full" />
    </div>
  );
}
