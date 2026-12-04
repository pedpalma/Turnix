"use client";

import type { SpecialDaysEdits } from "@/components/special-days-edits";
import { Button } from "@/components/ui/button";
import { ApiError } from "@/lib/api";
import { formatDay, formatMonthName } from "@/lib/dates";
import { joinNames } from "@/lib/schedule";

type UnsavedChangesProps = {
  edits: SpecialDaysEdits;
  /** Mês que está na tela. */
  month: string;
};

/** Barra presa ao pé da tela enquanto há mudanças da grade por salvar. */
export function UnsavedChanges({ edits, month }: UnsavedChangesProps) {
  const { count, months, outdatedDates, error, isSaving } = edits;
  const isOutdated = outdatedDates.length > 0;
  const isVisible = count > 0 || isOutdated;
  // Com os dias que mudaram já na tela, a mensagem geral da API não acrescenta nada.
  const showsError =
    error &&
    !(isOutdated && error instanceof ApiError && error.code === "DAY_CHANGED");
  const elsewhere = months.some((item) => item !== month)
    ? ` em ${joinNames(months.map((item) => formatMonthName(`${item}-01`)))}`
    : "";

  return (
    <div className="pointer-events-none sticky bottom-25 z-5 mt-5 md:bottom-5">
      <div
        className={
          isVisible
            ? "pointer-events-auto mx-auto grid max-w-160 gap-3 rounded-3xl bg-(--navigation) p-3 text-white shadow-lg md:pl-5"
            : undefined
        }
      >
        {/* Sempre na tela, para leitores anunciarem o que surge. */}
        <div role="alert" className="contents">
          {isOutdated && (
            <p className="px-2 pt-1 md:pl-0">
              {describeOutdated(outdatedDates)} Confira e refaça o que for
              preciso.
            </p>
          )}
          {isVisible && showsError && (
            <p className="px-2 pt-1 md:pl-0">{error.message}</p>
          )}
        </div>
        <div className="flex flex-wrap items-center justify-end gap-2.5">
          <p role="status" className="max-md:w-full max-md:px-2 md:mr-auto">
            {count > 0 &&
              `${count === 1 ? "1 mudança não salva" : `${count} mudanças não salvas`}${elsewhere}`}
          </p>
          {isVisible && (
            <Button
              variant="secondary"
              className="bg-white/15 not-data-disabled:hover:bg-white/25 max-md:flex-1"
              disabled={isSaving}
              onClick={edits.discard}
            >
              {count > 0 ? "Descartar" : "Entendi"}
            </Button>
          )}
          {count > 0 && (
            <Button
              className="max-md:flex-1"
              disabled={isSaving}
              focusableWhenDisabled
              onClick={edits.save}
            >
              {isSaving ? "Salvando…" : "Salvar"}
            </Button>
          )}
        </div>
      </div>
    </div>
  );
}

function describeOutdated(dates: string[]) {
  const days = joinNames(dates.map((date) => formatDay(date)));
  return dates.length === 1
    ? `O dia ${days} mudou na escala, e o que você tinha mudado nele foi desfeito.`
    : `Os dias ${days} mudaram na escala, e o que você tinha mudado neles foi desfeito.`;
}
