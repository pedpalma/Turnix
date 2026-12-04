"use client";

import { createContext, use, useEffect, useState, type ReactNode } from "react";

import {
  useChangeSpecialDays,
  useDaysOf,
  type AssignmentStatus,
  type Day,
} from "@/lib/months";
import { statusOf } from "@/lib/schedule";

/** Situações escolhidas em um dia e a versão dele na hora da escolha. */
type DayEdit = { version: number; statuses: Record<number, AssignmentStatus> };

export type SpecialDaysEdits = ReturnType<typeof useEdits>;

const EditsContext = createContext<SpecialDaysEdits | null>(null);

/**
 * Guarda as mudanças da grade de fins de semana que ainda não foram salvas. Fica acima das páginas,
 * porque o Next descarta as que deixam de ser visitadas.
 */
export function SpecialDaysEditsProvider({
  children,
}: {
  children: ReactNode;
}) {
  return <EditsContext value={useEdits()}>{children}</EditsContext>;
}

export function useSpecialDaysEdits() {
  const edits = use(EditsContext);
  if (!edits) {
    throw new Error(
      "useSpecialDaysEdits precisa de um SpecialDaysEditsProvider",
    );
  }
  return edits;
}

/**
 * Mudanças de qualquer mês. Se um dia muda na escala depois da escolha, as dele deixam de valer,
 * e as dos outros dias continuam.
 */
function useEdits() {
  const [edits, setEdits] = useState<Record<string, DayEdit>>({});
  const save = useChangeSpecialDays();
  const { days } = useDaysOf([
    ...new Set(Object.keys(edits).map((date) => date.slice(0, 7))),
  ]);

  const allChanges = Object.entries(edits)
    .sort(([a], [b]) => a.localeCompare(b))
    .map(([date, { version, statuses }]) => {
      const day = days.find((item) => item.date === date);
      return {
        date,
        version,
        isOutdated: day !== undefined && day.version !== version,
        // O que já está assim na escala, como logo depois de salvar, não é uma mudança.
        assignments: Object.entries(statuses)
          .map(([id, status]) => ({ employeeId: Number(id), status }))
          .filter(
            ({ employeeId, status }) =>
              !day || statusOf(day, employeeId) !== status,
          ),
      };
    });
  // A escala já chegou ao que foi escolhido, mesmo que a resposta ao salvar tenha se perdido.
  const done = allChanges
    .filter(
      ({ isOutdated, assignments }) => isOutdated && assignments.length === 0,
    )
    .map(({ date }) => date);
  if (done.length > 0) {
    setEdits(without(edits, done));
  }
  const changes = allChanges.filter(
    ({ assignments }) => assignments.length > 0,
  );
  const pending = changes.filter(({ isOutdated }) => !isOutdated);
  const count = pending.flatMap(({ assignments }) => assignments).length;

  const hasPending = count > 0;
  useEffect(() => {
    if (!hasPending) {
      return;
    }
    const confirmExit = (event: BeforeUnloadEvent) => event.preventDefault();
    window.addEventListener("beforeunload", confirmExit);
    return () => window.removeEventListener("beforeunload", confirmExit);
  }, [hasPending]);

  function chosenStatus({ date }: Day, employeeId: number) {
    return pending
      .find((change) => change.date === date)
      ?.assignments.find((assignment) => assignment.employeeId === employeeId)
      ?.status;
  }

  /** Alterna entre trabalho e folga. */
  function toggle(day: Day, employeeId: number) {
    if (save.isPending) {
      return;
    }
    save.reset();
    const saved = statusOf(day, employeeId);
    const status =
      (chosenStatus(day, employeeId) ?? saved) === "WORK" ? "OFF" : "WORK";
    const previous = edits[day.date];
    const statuses = {
      ...(previous?.version === day.version && previous.statuses),
    };
    if (status === saved) {
      delete statuses[employeeId];
    } else {
      statuses[employeeId] = status;
    }
    setEdits({ ...edits, [day.date]: { version: day.version, statuses } });
  }

  return {
    count,
    /** Meses com mudanças por salvar. */
    months: [...new Set(pending.map(({ date }) => date.slice(0, 7)))],
    /** Dias em que as mudanças deixaram de valer. */
    outdatedDates: changes
      .filter(({ isOutdated }) => isOutdated)
      .map(({ date }) => date),
    error: save.error,
    isSaving: save.isPending,
    /** Situação escolhida e ainda não salva, se houver. */
    chosenStatus,
    toggle,
    save: () =>
      save.mutate(
        pending.map(({ date, version, assignments }) => ({
          date,
          version,
          assignments,
        })),
        {
          onSuccess: (_data, saved) =>
            setEdits((current) =>
              without(
                current,
                saved.map(({ date }) => date),
              ),
            ),
        },
      ),
    discard: () => {
      save.reset();
      setEdits({});
    },
  };
}

function without(edits: Record<string, DayEdit>, dates: string[]) {
  return Object.fromEntries(
    Object.entries(edits).filter(([date]) => !dates.includes(date)),
  );
}
