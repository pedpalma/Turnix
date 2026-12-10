"use client";

import { cn } from "cn";
import { ArrowDownUp, ArrowLeftRight } from "lucide-react";

import { useAccount } from "@/components/session-gate";
import { SwapActions, SwapBadge } from "@/components/swap-parts";
import {
  swapNames,
  swapSteps,
  swapTitle,
  type StepState,
  type Swap,
} from "@/lib/swaps";
import { shortDate } from "@/lib/texts";

/** Uma troca, com as duas pessoas, as etapas e o que a conta pode fazer. */
export function SwapCard({ swap }: { swap: Swap }) {
  const { employeeId: ownEmployeeId } = useAccount();
  const names = swapNames(swap, ownEmployeeId);
  const titleId = `swap-${swap.id}`;
  // O tempo dos verbos acompanha a troca: aberta, aprovada ou que não aconteceu.
  const [leaves, enters] =
    swap.status === "APPROVED"
      ? ["Saiu de", "Entrou em"]
      : swap.status === "PENDING_COLLEAGUE" || swap.status === "PENDING_ADMIN"
        ? ["Sai de", "Entra em"]
        : ["Sairia de", "Entraria em"];

  return (
    <article
      aria-labelledby={titleId}
      className="rounded-3xl bg-card p-5 md:rounded-[26px] md:px-6.5 md:py-6"
    >
      <div className="flex flex-wrap items-start justify-between gap-x-3 gap-y-1.5">
        <h2 id={titleId}>{swapTitle(swap, ownEmployeeId)}</h2>
        <SwapBadge swap={swap} />
      </div>
      <div className="mt-4 grid items-center gap-2 sm:grid-cols-[minmax(0,1fr)_auto_minmax(0,1fr)] sm:gap-3">
        <Side
          name={names.requester}
          isOwn={swap.requester.employeeId === ownEmployeeId}
          lines={[
            `${leaves} ${shortDate(swap.requesterDate)}`,
            `${enters} ${shortDate(swap.colleagueDate)}`,
          ]}
        />
        <ArrowLeftRight
          aria-hidden
          className="mx-auto size-6 text-link max-sm:hidden"
        />
        <ArrowDownUp
          aria-hidden
          className="mx-auto size-5.5 text-link sm:hidden"
        />
        <Side
          name={names.colleague}
          isOwn={swap.colleague.employeeId === ownEmployeeId}
          lines={[
            `${leaves} ${shortDate(swap.colleagueDate)}`,
            `${enters} ${shortDate(swap.requesterDate)}`,
          ]}
        />
      </div>
      <Steps swap={swap} />
      <SwapActions swap={swap} />
    </article>
  );
}

type SideProps = { name: string; isOwn: boolean; lines: string[] };

function Side({ name, isOwn, lines }: SideProps) {
  return (
    <div className="flex min-w-0 items-center gap-3.5 rounded-[20px] bg-muted px-4.5 py-3.75">
      <span
        aria-hidden
        className={cn(
          "grid size-9 shrink-0 place-items-center rounded-full text-sm font-semibold",
          isOwn ? "bg-primary text-primary-foreground" : "bg-card",
        )}
      >
        {[...name][0].toUpperCase()}
      </span>
      <div className="min-w-0">
        <strong className="block font-semibold wrap-anywhere">{name}</strong>
        {lines.map((line) => (
          <span
            key={line}
            className="block text-[0.9375rem] text-muted-foreground"
          >
            {line}
          </span>
        ))}
      </div>
    </div>
  );
}

const stepStyles: Record<StepState, { item: string; dot: string }> = {
  done: { item: "text-foreground", dot: "bg-success" },
  current: {
    item: "font-semibold text-link",
    dot: "bg-link ring-4 ring-link-soft",
  },
  failed: { item: "text-danger", dot: "bg-danger" },
  pending: { item: "text-muted-foreground", dot: "bg-border" },
};

/** As etapas em linha. Cada uma diz por escrito em que pé está, não só pela cor. */
function Steps({ swap }: { swap: Swap }) {
  const { employeeId, role } = useAccount();
  const steps = swapSteps(swap, employeeId, role);
  return (
    <ol className="mt-5 flex gap-2 text-sm">
      {steps.map(({ label, state }, index) => {
        const next = steps[index + 1];
        return (
          <li
            key={label}
            aria-current={state === "current" ? "step" : undefined}
            className={cn(
              "relative min-w-0 pt-5",
              next ? "flex-1" : "flex-none text-right",
              stepStyles[state].item,
            )}
          >
            <span
              aria-hidden
              className={cn(
                "absolute top-0.75 size-2.5 rounded-full",
                next ? "left-0" : "right-0",
                stepStyles[state].dot,
              )}
            />
            {next && (
              <span
                aria-hidden
                className={cn(
                  "absolute top-1.75 right-1 left-4 h-0.5",
                  next.state === "done" || next.state === "current"
                    ? "bg-success"
                    : "bg-border",
                )}
              />
            )}
            {label}
          </li>
        );
      })}
    </ol>
  );
}
