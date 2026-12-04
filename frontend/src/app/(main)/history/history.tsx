"use client";

import { useRef, useState } from "react";

import { ChangeEntries } from "@/components/change-entries";
import { Loading, LoadError } from "@/components/loading";
import { Button } from "@/components/ui/button";
import { FormError } from "@/components/ui/form-error";
import { Panel } from "@/components/ui/panel";
import { Select } from "@/components/ui/select";
import { useChangeLog, type ChangeEntry } from "@/lib/change-log";
import { dateOf, formatDay, formatWeekday } from "@/lib/dates";
import { useFocusFallback } from "@/lib/focus-fallback";
import { useToday } from "@/lib/today";

export function History() {
  const [author, setAuthor] = useState<number | null>(null);
  // Da lista completa, para o filtro continuar na tela enquanto a filtrada carrega ou se ela falhar.
  const authors = useChangeLog().data?.authors ?? [];
  return (
    <>
      <div className="mb-5 flex max-w-205 flex-wrap items-center justify-between gap-x-5 gap-y-3 md:mb-6">
        <h1>Histórico</h1>
        {authors.length > 1 && (
          <Select
            aria-label="Alterações de"
            className="max-md:w-full md:w-56"
            value={author ?? ""}
            onChange={({ target }) =>
              setAuthor(target.value ? Number(target.value) : null)
            }
          >
            <option value="">Todas as contas</option>
            {authors.map(({ id, name }) => (
              <option key={id} value={id}>
                {name}
              </option>
            ))}
          </Select>
        )}
      </div>
      <Changes key={author} author={author} />
    </>
  );
}

function Changes({ author }: { author: number | null }) {
  const today = useToday();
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
  } = useChangeLog(author);
  const endRef = useRef<HTMLParagraphElement>(null);
  const focusFallback = useFocusFallback(endRef);

  if (!data || !today) {
    return errorUpdateCount > 0 ? (
      <LoadError
        isRetrying={isFetching}
        onRetry={() => refetch({ cancelRefetch: false })}
      />
    ) : (
      <Loading />
    );
  }

  const { entries, pageCount } = data;
  return (
    <div className="grid max-w-205 gap-5" {...focusFallback}>
      {entries.length === 0 && (
        <Panel>
          <p>Nenhuma alteração foi registrada ainda.</p>
        </Panel>
      )}
      {byDay(entries).map(([date, dayEntries]) => (
        <Panel key={date} aria-labelledby={`history-${date}`}>
          <h2 id={`history-${date}`} className="first-letter:uppercase">
            {dayTitle(date, today)}
          </h2>
          <ChangeEntries entries={dayEntries} />
        </Panel>
      ))}
      {hasNextPage ? (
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
            {isFetchingNextPage ? "Carregando…" : "Mostrar mais antigas"}
          </Button>
        </div>
      ) : (
        pageCount > 1 && (
          <p
            ref={endRef}
            tabIndex={-1}
            className="text-center text-muted-foreground"
          >
            Fim do histórico.
          </p>
        )
      )}
    </div>
  );
}

/** As mudanças já vêm em ordem. */
function byDay(entries: ChangeEntry[]) {
  const days = new Map<string, ChangeEntry[]>();
  for (const entry of entries) {
    const date = dateOf(entry.createdAt);
    days.set(date, [...(days.get(date) ?? []), entry]);
  }
  return [...days];
}

function dayTitle(date: string, today: string) {
  if (date === today) {
    return "Hoje";
  }
  const day = `${formatWeekday(date)}, ${formatDay(date)}`;
  return date.startsWith(today.slice(0, 4))
    ? day
    : `${day} de ${date.slice(0, 4)}`;
}
