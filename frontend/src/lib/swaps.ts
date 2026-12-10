import {
  useInfiniteQuery,
  useMutation,
  useQuery,
  useQueryClient,
} from "@tanstack/react-query";

import { notify } from "@/components/ui/toast";
import { api } from "@/lib/api";
import { refreshMonths, type Person } from "@/lib/months";
import type { Role } from "@/lib/session";
import { capitalize, shortDate } from "@/lib/texts";

export type SwapStatus =
  | "PENDING_COLLEAGUE"
  | "PENDING_ADMIN"
  | "APPROVED"
  | "REJECTED_BY_COLLEAGUE"
  | "REJECTED_BY_ADMIN"
  | "CANCELLED"
  /** A escala mudou em um dos dias, ou um deles chegou, antes de a troca terminar. */
  | "INVALIDATED";

export type SwapAction = "ACCEPT" | "REJECT" | "APPROVE" | "CANCEL";

export type Swap = {
  id: number;
  status: SwapStatus;
  requester: Person;
  colleague: Person;
  /** Dia em que quem pediu trabalharia e passa a folgar. */
  requesterDate: string;
  /** Dia em que o colega trabalharia e passa a folgar. */
  colleagueDate: string;
  createdAt: string;
  /** Quando o colega respondeu. */
  answeredAt: string | null;
  decidedAt: string | null;
  /** O que a conta pode fazer com a troca agora. */
  actions: SwapAction[];
};

export type SwapState = "open" | "closed";

/** @param next onde a página seguinte começa; nulo na última */
type SwapPage = { swaps: Swap[]; hasMore: boolean; next: string | null };

export type SwapOptions = {
  /** Dias que a pessoa pode oferecer: fins de semana e feriados, e dias úteis com troca na mesma semana. */
  dates: string[];
  /** Para o dia escolhido, os colegas de folga nele e os dias que cada um pode dar em troca. */
  colleagues: (Person & { dates: string[] })[];
};

// Dentro dos meses: uma mudança na escala pode encerrar trocas e mudar os dias possíveis.
const swapsKey = ["months", "swaps"];

/** Abertas, das mais próximas às mais distantes, ou concluídas, das mais recentes às mais antigas. */
export function useSwaps(state: SwapState) {
  return useInfiniteQuery({
    queryKey: [...swapsKey, state],
    queryFn: ({ pageParam, signal }) =>
      api<SwapPage>(
        `/swaps?state=${state}${pageParam ? `&after=${encodeURIComponent(pageParam)}` : ""}`,
        { signal },
      ),
    initialPageParam: null as string | null,
    // Cada página começa depois da última troca da anterior: uma troca que sai da lista não esconde outra.
    getNextPageParam: ({ next }) => next ?? undefined,
    select: ({ pages }) => ({
      // Proteção: uma troca nunca deveria vir em duas páginas.
      swaps: [
        ...new Map(
          pages.flatMap(({ swaps }) =>
            swaps.map((swap) => [swap.id, swap] as const),
          ),
        ).values(),
      ],
      pageCount: pages.length,
    }),
  });
}

/** A troca espera uma resposta de quem consulta. */
export function isWaiting({ actions }: Swap) {
  return actions.includes("ACCEPT") || actions.includes("APPROVE");
}

/** As que esperam uma resposta de quem consulta vêm primeiro. */
export function waitingFirst(swaps: Swap[]) {
  return [...swaps].sort((a, b) => Number(isWaiting(b)) - Number(isWaiting(a)));
}

/** @param date nulo para buscar só os dias que a pessoa pode oferecer */
export function useSwapOptions(date: string | null, enabled = true) {
  return useQuery({
    queryKey: [...swapsKey, "options", date],
    enabled,
    queryFn: ({ signal }) =>
      api<SwapOptions>(`/swaps/options${date ? `?date=${date}` : ""}`, {
        signal,
      }),
  });
}

export function useRequestSwap() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (swap: {
      colleagueId: number | null;
      requesterDate: string | null;
      colleagueDate: string | null;
    }) => api<Swap>("/swaps", { method: "POST", body: swap }),
    onSuccess: () => notify("Troca pedida."),
    onSettled: () => client.invalidateQueries({ queryKey: swapsKey }),
  });
}

const actionPaths: Record<SwapAction, string> = {
  ACCEPT: "accept",
  REJECT: "reject",
  APPROVE: "approve",
  CANCEL: "cancel",
};

const actionMessages: Record<SwapAction, string> = {
  ACCEPT: "Troca aceita. Falta o admin aprovar.",
  REJECT: "Troca recusada.",
  APPROVE: "Troca aprovada. A escala já mudou.",
  CANCEL: "Pedido cancelado.",
};

export function useAnswerSwap() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: ({ id, action }: { id: number; action: SwapAction }) =>
      api<Swap>(`/swaps/${id}/${actionPaths[action]}`, { method: "POST" }),
    onSuccess: (_swap, { action }) => notify(actionMessages[action]),
    // No aviso, e não junto da troca: ela pode ter mudado de situação e sair da lista.
    onError: (error) => notify(error.message),
    // A aprovação muda a escala; as outras respostas, só as trocas.
    onSettled: (_swap, _error, { action }) =>
      action === "APPROVE"
        ? refreshMonths(client)
        : client.invalidateQueries({ queryKey: swapsKey }),
  });
}

/** Nomes das duas pessoas, com "Você" no lugar de quem consulta. */
export function swapNames(swap: Swap, ownEmployeeId: number | null) {
  const nameOf = ({ employeeId, name }: Person) =>
    employeeId === ownEmployeeId ? "Você" : name;
  return {
    requester: nameOf(swap.requester),
    colleague: nameOf(swap.colleague),
  };
}

/** "Ana pediu para você" */
export function swapTitle(swap: Swap, ownEmployeeId: number | null) {
  const { requester, colleague } = swapNames(swap, ownEmployeeId);
  return `${requester} pediu para ${lower(colleague)}`;
}

/** "Ana e você" */
export function swapPeople(swap: Swap, ownEmployeeId: number | null) {
  const { requester, colleague } = swapNames(swap, ownEmployeeId);
  return `${requester} e ${lower(colleague)}`;
}

/** "Sáb, 19 dez por dom, 20 dez": o dia de quem pediu pelo dia do colega. */
export function swapDates({ requesterDate, colleagueDate }: Swap) {
  return `${capitalize(shortDate(requesterDate))} por ${shortDate(colleagueDate)}`;
}

/** Situação curta da troca, do ponto de vista de quem consulta. */
export function swapStatusText(
  swap: Swap,
  ownEmployeeId: number | null,
  role: Role,
) {
  switch (swap.status) {
    case "PENDING_COLLEAGUE":
      return `Falta ${lower(swapNames(swap, ownEmployeeId).colleague)} aceitar`;
    case "PENDING_ADMIN":
      return role === "ADMIN" ? "Falta você aprovar" : "Falta o admin aprovar";
    case "APPROVED":
      return "Aprovada";
    case "REJECTED_BY_COLLEAGUE":
    case "REJECTED_BY_ADMIN":
      return "Recusada";
    case "CANCELLED":
      return "Cancelada";
    case "INVALIDATED":
      return "Deixou de valer";
  }
}

export type StepState = "done" | "current" | "failed" | "pending";

/** As três etapas da troca: o pedido, a resposta do colega e a decisão do admin. */
export function swapSteps(
  swap: Swap,
  ownEmployeeId: number | null,
  role: Role,
): { label: string; state: StepState }[] {
  const colleague = swapNames(swap, ownEmployeeId).colleague;
  const admin = role === "ADMIN" ? "Você" : "Admin";
  const { status, answeredAt } = swap;
  const answer: { label: string; state: StepState } =
    status === "PENDING_COLLEAGUE"
      ? { label: `${colleague} precisa aceitar`, state: "current" }
      : status === "REJECTED_BY_COLLEAGUE"
        ? { label: `${colleague} recusou`, state: "failed" }
        : answeredAt !== null
          ? { label: `${colleague} aceitou`, state: "done" }
          : { label: `Resposta de ${lower(colleague)}`, state: "pending" };
  const decision: { label: string; state: StepState } =
    status === "PENDING_ADMIN"
      ? { label: `${admin} precisa aprovar`, state: "current" }
      : status === "APPROVED"
        ? { label: `${admin} aprovou`, state: "done" }
        : status === "REJECTED_BY_ADMIN"
          ? { label: `${admin} recusou`, state: "failed" }
          : status === "INVALIDATED"
            ? { label: "Deixou de valer", state: "failed" }
            : status === "CANCELLED"
              ? { label: "Pedido cancelado", state: "failed" }
              : { label: "Aprovação do admin", state: "pending" };
  return [{ label: "Pedido feito", state: "done" }, answer, decision];
}

function lower(name: string) {
  return name === "Você" ? "você" : name;
}
