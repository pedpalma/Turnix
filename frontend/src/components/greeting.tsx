"use client";

import { useAccount } from "@/components/session-gate";
import { displayName } from "@/lib/session";

export function Greeting() {
  return <h1 className="break-words">Olá, {displayName(useAccount())}</h1>;
}
