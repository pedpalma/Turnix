import type { Metadata } from "next";

import { SessionGate } from "@/components/session-gate";

import { LoginForm } from "./login-form";

export const metadata: Metadata = { title: "Entrar" };

export default function LoginPage() {
  return (
    <SessionGate allow="signed-out">
      <div className="mx-auto w-full max-w-100">
        <h1>Entrar</h1>
        <LoginForm />
        <p className="mt-5 text-[0.9375rem] text-muted-foreground">
          Esqueceu a senha? Peça uma nova ao administrador da escala.
        </p>
      </div>
    </SessionGate>
  );
}
