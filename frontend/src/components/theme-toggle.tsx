"use client";

import { Moon, Sun } from "lucide-react";

import { Button } from "@/components/ui/button";

function toggleTheme() {
  const dark = document.documentElement.classList.toggle("dark");
  try {
    localStorage.setItem("theme", dark ? "dark" : "light");
  } catch {
    // Sem armazenamento disponível, a escolha vale só até recarregar a página.
  }
}

/** O ícone e o nome do botão mudam por CSS, porque o servidor não conhece o tema. */
export function ThemeToggle() {
  return (
    <Button variant="icon" onClick={toggleTheme}>
      <Moon aria-hidden className="size-5.5 dark:hidden" />
      <Sun aria-hidden className="hidden size-5.5 dark:block" />
      <span className="sr-only dark:hidden">Usar tema escuro</span>
      <span className="sr-only not-dark:hidden">Usar tema claro</span>
    </Button>
  );
}
