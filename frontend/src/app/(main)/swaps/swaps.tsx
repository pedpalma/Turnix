"use client";

import { useRef, useState, type RefObject } from "react";

import { Loading, LoadError } from "@/components/loading";
import { RequestSwap } from "@/components/request-swap";
import { useAccount } from "@/components/session-gate";
import { Button } from "@/components/ui/button";
import { ChoiceGroup } from "@/components/ui/choice-group";
import { FormError } from "@/components/ui/form-error";
import { Panel } from "@/components/ui/panel";
import { useFocusFallback } from "@/lib/focus-fallback";
import { useSwaps, waitingFirst, type SwapState } from "@/lib/swaps";

import { OwnDays } from "./own-days";
import { SwapCard } from "./swap-card";

export function Swaps() {
  const { employeeId } = useAccount();
  // Admin e RH veem as trocas da equipe toda.
  const seesAll = employeeId === null;
  const [state, setState] = useState<SwapState>("open");
  const headingRef = useRef<HTMLHeadingElement>(null);

  const tabs = (
    <ChoiceGroup
      legend="Mostrar"
      hideLegend
      name="swap-state"
      value={state}
      options={[
        { value: "open", label: "Em aberto" },
        { value: "closed", label: "Concluídas" },
      ]}
      onValueChange={setState}
    />
  );

  return (
    <>
      <div className="mb-5 flex flex-wrap items-center justify-between gap-x-5 gap-y-3 md:mb-6">
        <h1 ref={headingRef} tabIndex={-1}>
          Trocas
        </h1>
        {seesAll ? (
          tabs
        ) : (
          <RequestSwap render={<Button />} onRequested={() => setState("open")}>
            Pedir troca
          </RequestSwap>
        )}
      </div>
      {seesAll ? (
        <SwapList key={state} state={state} fallbackRef={headingRef} />
      ) : (
        <div className="grid items-start gap-5 lg:grid-cols-[minmax(0,1fr)_350px]">
          <div className="grid min-w-0 gap-4">
            {tabs}
            <SwapList key={state} state={state} fallbackRef={headingRef} />
          </div>
          <OwnDays />
        </div>
      )}
    </>
  );
}

type SwapListProps = {
  state: SwapState;
  /** Recebe o foco quando uma resposta tira a troca da lista. */
  fallbackRef: RefObject<HTMLElement | null>;
};

function SwapList({ state, fallbackRef }: SwapListProps) {
  const { employeeId } = useAccount();
  // Admin e RH veem as trocas da equipe toda.
  const seesAll = employeeId === null;
  const {
    data,
    error,
    errorUpdateCount,
    isFetching,
    isFetchingNextPage,
    isFetchNextPageError,
    hasNextPage,
    fetchNextPage,
    refetch,
  } = useSwaps(state);
  const focusFallback = useFocusFallback(fallbackRef);

  if (!data) {
    return errorUpdateCount > 0 ? (
      <LoadError
        isRetrying={isFetching}
        onRetry={() => refetch({ cancelRefetch: false })}
      />
    ) : (
      <Loading />
    );
  }

  const swaps = state === "open" ? waitingFirst(data.swaps) : data.swaps;
  return (
    <div className="grid gap-4" {...focusFallback}>
      {swaps.length === 0 ? (
        <Panel className="py-10 text-center">
          <h2>
            {state === "open"
              ? "Nenhuma troca em aberto"
              : "Nenhuma troca concluída"}
          </h2>
          {state === "open" && (
            <p className="mt-1 text-muted-foreground">
              {seesAll
                ? "Os pedidos da equipe aparecem aqui."
                : "Para trocar um dia, escolha um dos seus próximos dias de trabalho."}
            </p>
          )}
        </Panel>
      ) : (
        <div
          className={
            seesAll
              ? "grid items-start gap-4 xl:grid-cols-2 xl:gap-5"
              : "grid gap-4"
          }
        >
          {swaps.map((swap) => (
            <SwapCard key={swap.id} swap={swap} />
          ))}
        </div>
      )}
      {hasNextPage && (
        <div className="justify-self-center text-center">
          <FormError error={isFetchNextPageError ? error : null} />
          <Button
            variant="secondary"
            className="mt-1 bg-card"
            onClick={() => {
              if (!isFetching) {
                void fetchNextPage();
              }
            }}
          >
            {isFetchingNextPage ? "Carregando…" : "Mostrar mais"}
          </Button>
        </div>
      )}
    </div>
  );
}
