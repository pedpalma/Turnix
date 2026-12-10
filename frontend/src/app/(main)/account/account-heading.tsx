"use client";

import { LogoutButton } from "@/components/logout-button";
import { useAccount } from "@/components/session-gate";
import { displayName } from "@/lib/session";

export function AccountHeading() {
  const account = useAccount();
  const { username, role } = account;
  return (
    <div className="mb-6 flex items-start justify-between gap-4">
      <div className="min-w-0">
        <h1 className="break-words">{displayName(account)}</h1>
        <p className="mt-1.5 break-words text-muted-foreground">
          {role === "ADMIN"
            ? `Conta de administrador, usuário ${username}`
            : role === "HR"
              ? `Conta do RH, usuário ${username}`
              : `Usuário ${username}`}
        </p>
      </div>
      <LogoutButton variant="secondary" className="bg-card" />
    </div>
  );
}
