import { useSyncExternalStore } from "react";

import { dateOf } from "@/lib/dates";

function subscribe(onChange: () => void) {
  const timer = setInterval(onChange, 60_000);
  return () => clearInterval(timer);
}

/** Data de hoje em São Paulo, como "2030-01-31". É null no servidor, porque a página é gerada antes. */
export function useToday() {
  return useSyncExternalStore(
    subscribe,
    () => dateOf(new Date()),
    () => null,
  );
}
