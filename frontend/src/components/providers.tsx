"use client";

import {
  MutationCache,
  QueryCache,
  QueryClient,
  QueryClientProvider,
} from "@tanstack/react-query";
import { useState, type ReactNode } from "react";

import { Toaster } from "@/components/ui/toast";
import { ApiError } from "@/lib/api";
import { handleSessionError } from "@/lib/session";

function createQueryClient() {
  const client: QueryClient = new QueryClient({
    queryCache: new QueryCache({
      onError: (error) => handleSessionError(client, error),
    }),
    mutationCache: new MutationCache({
      onError: (error) => handleSessionError(client, error),
    }),
    defaultOptions: {
      queries: {
        staleTime: 30_000,
        // Sem rede, falha na hora e mostra o erro, em vez de esperar a conexão voltar.
        networkMode: "always",
        retry: (failures, error) =>
          failures < 1 &&
          !(
            error instanceof ApiError &&
            error.status >= 400 &&
            error.status < 500
          ),
      },
      mutations: { networkMode: "always" },
    },
  });
  return client;
}

export function Providers({ children }: { children: ReactNode }) {
  const [client] = useState(createQueryClient);
  return (
    <QueryClientProvider client={client}>
      {children}
      <Toaster />
    </QueryClientProvider>
  );
}
