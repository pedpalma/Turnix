"use client";

import { useId, useState } from "react";

import { useAccount } from "@/components/session-gate";
import { Button } from "@/components/ui/button";
import type { ChangeEntry } from "@/lib/change-log";
import { describeAction, describeItems } from "@/lib/change-text";
import { dateOf, formatShortDay, timeOf } from "@/lib/dates";

type ChangeEntriesProps = {
  entries: ChangeEntry[];
  /** Para quando a lista não está separada por dia. */
  showDate?: boolean;
};

export function ChangeEntries({ entries, showDate }: ChangeEntriesProps) {
  return (
    <ul className="mt-2 divide-y">
      {entries.map((entry) => (
        <Entry key={entry.id} entry={entry} showDate={showDate} />
      ))}
    </ul>
  );
}

/** Uma mudança de plantão pode ter uma linha por semana do ano. */
const COLLAPSED_LINES = 4;

function Entry({
  entry,
  showDate,
}: {
  entry: ChangeEntry;
  showDate?: boolean;
}) {
  const account = useAccount();
  const [expanded, setExpanded] = useState(false);
  const listId = useId();
  const { author, createdAt } = entry;
  const lines = describeItems(entry);
  // Esconder uma linha só trocaria uma linha por um botão.
  const isLong = lines.length > COLLAPSED_LINES + 1;
  const shown = isLong && !expanded ? lines.slice(0, COLLAPSED_LINES) : lines;

  return (
    <li className="py-3">
      <div className="flex items-baseline justify-between gap-4">
        <p className="min-w-0 break-words">
          <strong className="font-semibold">
            {author === null
              ? "Servidor"
              : author.id === account.id
                ? "Você"
                : author.name}
          </strong>{" "}
          {describeAction(entry)}
        </p>
        <time
          dateTime={createdAt}
          className="shrink-0 text-right text-muted-foreground"
        >
          {showDate && `${formatShortDay(dateOf(createdAt))}, `}
          {timeOf(createdAt)}
        </time>
      </div>
      {shown.length > 0 && (
        <ul
          id={listId}
          className="mt-1 grid gap-1 text-[0.9375rem] break-words text-muted-foreground"
        >
          {shown.map((line) => (
            <li key={line} className="min-w-0">
              {line}
            </li>
          ))}
        </ul>
      )}
      {isLong && (
        <Button
          variant="link"
          aria-expanded={expanded}
          aria-controls={listId}
          onClick={() => setExpanded(!expanded)}
        >
          {expanded
            ? "Mostrar menos"
            : `Mostrar mais ${lines.length - COLLAPSED_LINES}`}
        </Button>
      )}
    </li>
  );
}
