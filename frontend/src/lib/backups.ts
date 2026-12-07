import { useMutation, useQueryClient } from "@tanstack/react-query";

import { notify } from "@/components/ui/toast";
import { api, ApiError, apiFile } from "@/lib/api";
import { forgetSession } from "@/lib/session";

/** O que um backup conferido contém. */
export type BackupSummary = {
  /** Quando foi gerado. */
  createdAt: string;
  accounts: number;
  months: number;
  /** Registros do histórico. */
  changes: number;
};

export function useDownloadBackup() {
  return useMutation({
    mutationFn: () => apiFile("/backups", { method: "POST" }),
    onSuccess: ({ blob, fileName }) => {
      save(blob, fileName);
      notify("Backup baixado.");
    },
  });
}

/** Mesmo limite da API. Acima dele, o servidor pode cortar o envio sem responder. */
const maxSize = 8 * 1024 * 1024;

/** Confere o arquivo na API, sem mudar nada. */
export function useVerifyBackup() {
  return useMutation({
    mutationFn: (file: File) => {
      if (file.size > maxSize) {
        throw new ApiError(413, {
          code: "FILE_TOO_LARGE",
          detail:
            "O arquivo passa de 8 MB e não pode ser um backup do sistema.",
        });
      }
      return api<BackupSummary>("/backups/verify", {
        method: "POST",
        body: form({ file }),
      });
    },
  });
}

/** Depois de restaurar, todas as sessões terminam, inclusive esta. */
export function useRestoreBackup() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: ({ file, password }: { file: File; password: string }) =>
      api("/backups/restore", {
        method: "POST",
        body: form({ file, password }),
      }),
    onSuccess: () => {
      notify("Backup restaurado. Entre de novo.");
      return forgetSession(client);
    },
  });
}

function form(fields: Record<string, string | Blob>) {
  const data = new FormData();
  for (const [name, value] of Object.entries(fields)) {
    data.append(name, value);
  }
  return data;
}

function save(blob: Blob, fileName: string) {
  const url = URL.createObjectURL(blob);
  const link = document.createElement("a");
  link.href = url;
  link.download = fileName;
  document.body.append(link);
  link.click();
  link.remove();
  // O navegador precisa do endereço até começar a salvar.
  setTimeout(() => URL.revokeObjectURL(url), 60_000);
}
