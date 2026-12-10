"use client";

import { cn } from "cn";

import { useAccount } from "@/components/session-gate";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import {
  isWaiting,
  swapStatusText,
  useAnswerSwap,
  type Swap,
  type SwapAction,
} from "@/lib/swaps";

/** A situação da troca, em destaque quando ela espera quem consulta. */
export function SwapBadge({ swap }: { swap: Swap }) {
  const { employeeId, role } = useAccount();
  const tone =
    swap.status === "APPROVED"
      ? "success"
      : swap.status === "REJECTED_BY_COLLEAGUE" ||
          swap.status === "REJECTED_BY_ADMIN"
        ? "danger"
        : isWaiting(swap)
          ? "info"
          : "neutral";
  return (
    <Badge tone={tone} className="whitespace-normal">
      {swapStatusText(swap, employeeId, role)}
    </Badge>
  );
}

const labels: Record<SwapAction, string> = {
  ACCEPT: "Aceitar",
  APPROVE: "Aprovar",
  REJECT: "Recusar",
  CANCEL: "Cancelar pedido",
};

type SwapActionsProps = {
  swap: Swap;
  /** Para listas curtas, como a do Início: sem cancelar, com botões menores. */
  compact?: boolean;
  className?: string;
};

/** Os botões do que a conta pode fazer com a troca agora. */
export function SwapActions({ swap, compact, className }: SwapActionsProps) {
  const answer = useAnswerSwap();
  // Recusar vem antes da resposta positiva, como nas outras janelas.
  const actions = (["CANCEL", "REJECT", "ACCEPT", "APPROVE"] as const).filter(
    (action) =>
      swap.actions.includes(action) && !(compact && action === "CANCEL"),
  );
  if (actions.length === 0) {
    return null;
  }
  return (
    <div
      className={cn(
        "mt-4 flex flex-wrap gap-2.5",
        !compact && "justify-end",
        className,
      )}
    >
      {actions.map((action) => (
        <Button
          key={action}
          variant={
            action === "ACCEPT" || action === "APPROVE"
              ? "primary"
              : "secondary"
          }
          className={cn(compact && "min-h-10.5 px-4.5")}
          onClick={() => {
            if (!answer.isPending) {
              answer.mutate({ id: swap.id, action });
            }
          }}
        >
          {answer.isPending && answer.variables.action === action
            ? "Enviando…"
            : labels[action]}
        </Button>
      ))}
    </div>
  );
}
