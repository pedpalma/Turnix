import { useSyncExternalStore } from "react";

const formatter = new Intl.DateTimeFormat("en-CA", {
  timeZone: "America/Sao_Paulo",
});

function subscribe(onChange: () => void) {
  const timer = setInterval(onChange, 60_000);
  return () => clearInterval(timer);
}

/** Data de hoje em São Paulo, como "2030-01-31". É null no servidor, porque a página é gerada antes. */
export function useToday() {
  return useSyncExternalStore(
    subscribe,
    () => formatter.format(new Date()),
    () => null,
  );
}
