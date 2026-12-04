"use client";

import Link from "next/link";

import { ChangeEntries } from "@/components/change-entries";
import { Loading, LoadError } from "@/components/loading";
import { buttonVariants } from "@/components/ui/button";
import { Panel } from "@/components/ui/panel";
import { useChangeLog } from "@/lib/change-log";

const SHOWN = 3;

export function RecentChanges() {
  const { data, errorUpdateCount, isFetching, refetch } = useChangeLog();
  return (
    <Panel>
      <div className="flex flex-wrap items-center justify-between gap-x-3">
        <h2>Últimas alterações</h2>
        <Link href="/history" className={buttonVariants({ variant: "link" })}>
          Ver histórico
        </Link>
      </div>
      {data ? (
        data.entries.length > 0 ? (
          <ChangeEntries entries={data.entries.slice(0, SHOWN)} showDate />
        ) : (
          <p className="mt-2">Nenhuma alteração foi registrada ainda.</p>
        )
      ) : errorUpdateCount > 0 ? (
        <LoadError
          isRetrying={isFetching}
          onRetry={() => refetch({ cancelRefetch: false })}
        />
      ) : (
        <Loading />
      )}
    </Panel>
  );
}
