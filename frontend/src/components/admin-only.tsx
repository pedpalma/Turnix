"use client";

import { useRouter } from "next/navigation";
import { useEffect, type ReactNode } from "react";

import { useAccount } from "@/components/session-gate";
import { seesEverything } from "@/lib/session";

/** Leva ao início quem não é admin nem RH. Serve à navegação: quem protege os dados é a API. */
export function AdminOnly({ children }: { children: ReactNode }) {
  const router = useRouter();
  const allowed = seesEverything(useAccount().role);

  useEffect(() => {
    if (!allowed) {
      router.replace("/");
    }
  }, [allowed, router]);

  return allowed ? children : null;
}
