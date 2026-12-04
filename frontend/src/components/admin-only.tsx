"use client";

import { useRouter } from "next/navigation";
import { useEffect, type ReactNode } from "react";

import { useAccount } from "@/components/session-gate";

/** Leva ao início quem não é admin. Serve à navegação: quem protege os dados é a API. */
export function AdminOnly({ children }: { children: ReactNode }) {
  const router = useRouter();
  const isAdmin = useAccount().role === "ADMIN";

  useEffect(() => {
    if (!isAdmin) {
      router.replace("/");
    }
  }, [isAdmin, router]);

  return isAdmin ? children : null;
}
