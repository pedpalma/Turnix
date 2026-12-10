"use client";

import { useState } from "react";

import { useAccount } from "@/components/session-gate";
import { Badge } from "@/components/ui/badge";
import { Button, buttonVariants } from "@/components/ui/button";
import { Dialog, DialogContent, DialogTrigger } from "@/components/ui/dialog";
import { DialogForm } from "@/components/ui/dialog-form";
import { fieldErrors, FormError } from "@/components/ui/form-error";
import { Panel } from "@/components/ui/panel";
import { PasswordField } from "@/components/ui/password-field";
import {
  useDownloadBackup,
  useRestoreBackup,
  useVerifyBackup,
  type BackupSummary,
} from "@/lib/backups";
import { formatDateTime } from "@/lib/dates";

/** Só o admin baixa e restaura. */
export function Backup() {
  return useAccount().role === "ADMIN" && <BackupPanel />;
}

function BackupPanel() {
  const download = useDownloadBackup();

  return (
    <Panel>
      <h2>Backup</h2>
      <p className="mt-2 text-muted-foreground">
        Baixe um arquivo .sql com contas, escala e histórico. Ele contém dados
        da equipe: guarde em lugar seguro.
      </p>
      <Button
        variant="secondary"
        className="mt-4"
        onClick={() => {
          if (!download.isPending) {
            download.mutate();
          }
        }}
      >
        {download.isPending ? "Gerando…" : "Baixar backup"}
      </Button>
      <FormError error={download.error} />
      <Restore />
    </Panel>
  );
}

function Restore() {
  const verify = useVerifyBackup();
  const [file, setFile] = useState<File | null>(null);

  return (
    <div className="mt-6 border-t pt-5">
      <h3 className="font-semibold">Restaurar</h3>
      <p className="mt-1 text-muted-foreground">
        Escolha um backup. O arquivo é conferido antes de liberar a restauração.
      </p>
      <label
        className={buttonVariants({
          variant: "secondary",
          className:
            "mt-4 cursor-pointer has-[input:focus-visible]:outline-3 has-[input:focus-visible]:outline-offset-2 has-[input:focus-visible]:outline-link",
        })}
      >
        Escolher arquivo
        <input
          type="file"
          accept=".sql"
          className="sr-only"
          onChange={({ target }) => {
            const chosen = target.files?.[0];
            // Sem isto, escolher o mesmo arquivo de novo não faria nada.
            target.value = "";
            if (chosen) {
              setFile(chosen);
              verify.mutate(chosen);
            }
          }}
        />
      </label>
      <div aria-live="polite">
        {file && (
          <p className="mt-3 break-words text-muted-foreground">{file.name}</p>
        )}
        {verify.isPending ? (
          <p className="mt-2">Conferindo o arquivo…</p>
        ) : (
          file && verify.data && <Verified file={file} summary={verify.data} />
        )}
      </div>
      {!verify.isPending && <FormError error={verify.error} />}
    </div>
  );
}

function Verified({ file, summary }: { file: File; summary: BackupSummary }) {
  const [open, setOpen] = useState(false);
  const { createdAt, accounts, months, changes } = summary;

  return (
    <div className="mt-3 rounded-2xl bg-muted p-4">
      <Badge tone="success">Arquivo conferido</Badge>
      <p className="mt-2.5 font-semibold">
        Gerado em {formatDateTime(createdAt)}
      </p>
      <p className="text-muted-foreground">
        {count(accounts, "conta", "contas")}, {count(months, "mês", "meses")} e{" "}
        {count(changes, "registro", "registros")} no histórico
      </p>
      <Dialog open={open} onOpenChange={setOpen} disablePointerDismissal>
        <DialogTrigger render={<Button className="mt-4" />}>
          Restaurar este backup
        </DialogTrigger>
        <DialogContent
          title="Restaurar backup?"
          description="Tudo volta a como estava no backup, e o que mudou depois dele se perde. Todos precisam entrar de novo, com as senhas daquela data. Antes, o sistema guarda uma cópia do estado atual no servidor."
        >
          <RestoreForm file={file} />
        </DialogContent>
      </Dialog>
    </div>
  );
}

function RestoreForm({ file }: { file: File }) {
  const restore = useRestoreBackup();
  const fields = fieldErrors(restore.error);
  return (
    <DialogForm
      error={restore.error}
      fields={["password"]}
      isPending={restore.isPending}
      submitLabel="Restaurar"
      pendingLabel="Restaurando…"
      onSubmit={(data) =>
        restore.mutate({ file, password: String(data.get("password")) })
      }
    >
      <PasswordField
        label="Sua senha"
        name="password"
        autoComplete="current-password"
        error={fields.password}
      />
    </DialogForm>
  );
}

function count(value: number, one: string, many: string) {
  return `${value} ${value === 1 ? one : many}`;
}
