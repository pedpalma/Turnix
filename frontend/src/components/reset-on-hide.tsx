"use client";

import { Fragment, useEffect, useState, type ReactNode } from "react";

/**
 * Recria o conteúdo quando a página sai da tela. O Next a mantém montada e escondida,
 * e uma senha digitada continuaria nela.
 */
export function ResetOnHide({ children }: { children: ReactNode }) {
  const [visit, setVisit] = useState(0);
  useEffect(() => () => setVisit((current) => current + 1), []);
  return <Fragment key={visit}>{children}</Fragment>;
}
