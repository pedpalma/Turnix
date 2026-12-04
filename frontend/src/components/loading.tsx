import { Button } from "@/components/ui/button";

export function Loading() {
  return (
    <p
      role="status"
      className="m-auto animate-appear-late p-6 text-center text-muted-foreground"
    >
      Carregando…
    </p>
  );
}

type LoadErrorProps = { isRetrying: boolean; onRetry: () => void };

export function LoadError({ isRetrying, onRetry }: LoadErrorProps) {
  return (
    <div className="m-auto grid max-w-100 justify-items-center gap-4 p-6 text-center">
      <p role="alert">
        Não foi possível falar com o servidor. Tente de novo em instantes.
      </p>
      <Button onClick={onRetry}>
        {isRetrying ? "Tentando…" : "Tentar de novo"}
      </Button>
    </div>
  );
}
