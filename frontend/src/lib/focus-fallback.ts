import { useEffect, useRef, type FocusEvent, type RefObject } from "react";

/**
 * Leva o foco a outro lugar quando o elemento focado some da tela, como o botão de um item removido.
 * Deve ser usado no componente que muda o conteúdo, com o resultado aplicado ao elemento em volta dele.
 */
export function useFocusFallback(fallback: RefObject<HTMLElement | null>) {
  const focused = useRef<Element | null>(null);

  useEffect(() => {
    if (focused.current && !focused.current.isConnected) {
      focused.current = null;
      fallback.current?.focus();
    }
  });

  return {
    onFocus: (event: FocusEvent) => {
      focused.current = event.target;
    },
    onBlur: () => {
      focused.current = null;
    },
  };
}
