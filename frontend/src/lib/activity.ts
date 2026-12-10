/** Tempo sem mexer no site depois do qual um pedido passa a ser visto como automático. */
const RECENT_MS = 60_000;

let lastActivity = Date.now();

if (typeof window !== "undefined") {
  const mark = () => {
    lastActivity = Date.now();
  };
  for (const event of ["pointerdown", "keydown", "wheel", "touchstart"]) {
    window.addEventListener(event, mark, { capture: true, passive: true });
  }
  window.addEventListener("focus", mark);
  document.addEventListener("visibilitychange", () => {
    if (document.visibilityState === "visible") {
      mark();
    }
  });
}

/**
 * Se alguém mexeu no site há pouco. Os pedidos feitos sem isso, como a consulta periódica do sininho, não renovam a
 * sessão, que termina depois de uma hora sem uso mesmo com o site aberto.
 */
export function isRecentlyActive() {
  return Date.now() - lastActivity < RECENT_MS;
}
