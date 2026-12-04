/** Avisos que informam e não impedem de salvar. Fica sempre na tela, para leitores anunciarem os que surgem. */
export function Warnings({
  messages,
  check = "done",
}: {
  messages: string[];
  /** Situação da consulta de que os avisos dependem: sem ela, a falta de avisos não quer dizer nada. */
  check?: "pending" | "failed" | "done";
}) {
  return (
    <div role="status">
      {check === "pending" && (
        <p className="animate-appear-late text-muted-foreground">
          Conferindo a escala…
        </p>
      )}
      {check === "failed" && (
        <p className="font-medium text-warning">
          Não foi possível conferir se há avisos.
        </p>
      )}
      {messages.length > 0 && (
        <ul className="grid gap-1 rounded-2xl bg-warning-soft px-4 py-3 font-medium text-warning">
          {messages.map((message) => (
            <li key={message} className="wrap-anywhere">
              {message}
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
