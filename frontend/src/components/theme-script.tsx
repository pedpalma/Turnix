// Roda antes da primeira pintura, para a página não piscar no tema errado.
// Sem escolha salva, acompanha o tema do sistema.
const script = `(() => {
  const system = matchMedia("(prefers-color-scheme: dark)");
  const apply = () => {
    let saved = null;
    try { saved = localStorage.getItem("theme"); } catch {}
    const dark = saved ? saved === "dark" : system.matches;
    document.documentElement.classList.toggle("dark", dark);
  };
  apply();
  system.addEventListener("change", apply);
})()`;

export function ThemeScript() {
  return <script dangerouslySetInnerHTML={{ __html: script }} />;
}
