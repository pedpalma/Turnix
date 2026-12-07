"use client";

import Link from "next/link";
import { useRef } from "react";

import { useAccount } from "@/components/session-gate";
import { SwapActions, SwapBadge } from "@/components/swap-parts";
import { buttonVariants } from "@/components/ui/button";
import { Panel } from "@/components/ui/panel";
import { useFocusFallback } from "@/lib/focus-fallback";
import { swapDates, swapPeople, useSwaps, waitingFirst } from "@/lib/swaps";

const SHOWN = 4;

/** As trocas abertas primeiro, as que esperam a pessoa no topo, e depois as concluídas mais recentes. */
export function SwapsSummary() {
  const { employeeId } = useAccount();
  const open = useSwaps("open");
  const closed = useSwaps("closed");
  const titleRef = useRef<HTMLHeadingElement>(null);
  const focusFallback = useFocusFallback(titleRef);

  const swaps = [
    ...waitingFirst(open.data?.swaps ?? []),
    ...(closed.data?.swaps ?? []),
  ].slice(0, SHOWN);

  return (
    <Panel aria-labelledby="swaps-title" {...focusFallback}>
      <div className="flex items-center justify-between gap-3">
        <h2 id="swaps-title" ref={titleRef} tabIndex={-1}>
          Trocas
        </h2>
        <Link href="/swaps" className={buttonVariants({ variant: "link" })}>
          Ver todas
        </Link>
      </div>
      {!open.data || !closed.data ? (
        open.isError || closed.isError ? (
          <p role="alert" className="mt-3">
            Não foi possível falar com o servidor. Tente de novo em instantes.
          </p>
        ) : (
          <p role="status" className="mt-3 text-muted-foreground">
            Carregando…
          </p>
        )
      ) : swaps.length === 0 ? (
        <p className="mt-3 text-muted-foreground">
          Nenhuma troca por enquanto.
        </p>
      ) : (
        <ul className="mt-1 divide-y">
          {swaps.map((swap) => (
            <li key={swap.id} className="py-3.5">
              <div className="flex flex-wrap items-start justify-between gap-x-3 gap-y-1.5">
                <strong className="font-semibold">
                  {swapPeople(swap, employeeId)}
                </strong>
                <SwapBadge swap={swap} />
              </div>
              <p className="mt-0.5 text-[0.9375rem] text-muted-foreground">
                {swapDates(swap)}
              </p>
              <SwapActions swap={swap} compact />
            </li>
          ))}
        </ul>
      )}
    </Panel>
  );
}
