import type { Metadata } from "next";

import { SessionGate } from "@/components/session-gate";

import { FirstAccess } from "./first-access";

export const metadata: Metadata = { title: "Primeiro acesso" };

export default function FirstAccessPage() {
  return (
    <SessionGate allow="password-pending">
      <FirstAccess />
    </SessionGate>
  );
}
