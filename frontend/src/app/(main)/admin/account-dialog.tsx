"use client";

import { useId, useState, type ComponentProps } from "react";

import { useAccount } from "@/components/session-gate";
import { Button } from "@/components/ui/button";
import { ChoiceGroup } from "@/components/ui/choice-group";
import {
  Dialog,
  DialogActions,
  DialogClose,
  DialogContent,
} from "@/components/ui/dialog";
import { DialogForm } from "@/components/ui/dialog-form";
import { Field } from "@/components/ui/field";
import { fieldErrors } from "@/components/ui/form-error";
import { SelectRow } from "@/components/ui/select";
import {
  useCreateAccount,
  useDeactivateAccount,
  useIsChangingAccount,
  useResetPassword,
  useUpdateAccount,
  type AccountAccess,
  type ManagedAccount,
} from "@/lib/accounts";
import { weekdayNames, weekdays, type Weekday } from "@/lib/schedule-rules";
import { displayName, roleLabels, type Account } from "@/lib/session";
import { capitalize } from "@/lib/texts";

export type Step =
  | { kind: "create" }
  | { kind: "access"; access: AccountAccess }
  | { kind: "edit" | "reset" | "deactivate"; account: ManagedAccount };

type AccountDialogProps = {
  open: boolean;
  step: Step | null;
  onStepChange: (step: Step) => void;
  onClose: () => void;
  onClosed: () => void;
  finalFocus: ComponentProps<typeof DialogContent>["finalFocus"];
};

/** Janela única para as ações de conta, porque uma leva à outra. */
export function AccountDialog({
  open,
  step,
  onStepChange,
  onClose,
  onClosed,
  finalFocus,
}: AccountDialogProps) {
  const isChanging = useIsChangingAccount();
  return (
    <Dialog
      open={open}
      // Um toque fora não pode descartar o que foi digitado nem a senha que só aparece uma vez.
      disablePointerDismissal
      onOpenChange={(nextOpen) => {
        // A resposta em andamento pode trazer a senha.
        if (!nextOpen && !isChanging) {
          onClose();
        }
      }}
      onOpenChangeComplete={(isOpen) => {
        if (!isOpen) {
          onClosed();
        }
      }}
    >
      {step && (
        <DialogContent title={titleOf(step)} finalFocus={finalFocus}>
          <StepContent
            step={step}
            onStepChange={onStepChange}
            onClose={onClose}
          />
        </DialogContent>
      )}
    </Dialog>
  );
}

function titleOf(step: Step) {
  switch (step.kind) {
    case "create":
      return "Adicionar conta";
    case "access":
      return `Acesso de ${displayName(step.access.account)}`;
    case "edit":
      return `Editar ${displayName(step.account)}`;
    case "reset":
      return `Nova senha para ${displayName(step.account)}`;
    case "deactivate":
      return `Desativar ${displayName(step.account)}?`;
  }
}

type StepContentProps = Pick<AccountDialogProps, "onStepChange" | "onClose"> & {
  step: Step;
};

function StepContent({ step, onStepChange, onClose }: StepContentProps) {
  const showAccess = (access: AccountAccess) =>
    onStepChange({ kind: "access", access });
  switch (step.kind) {
    case "create":
      return <CreateForm onCreated={showAccess} />;
    case "access":
      return <Access access={step.access} />;
    case "edit":
      return (
        <EditForm
          account={step.account}
          onSaved={onClose}
          onDeactivate={() =>
            onStepChange({ kind: "deactivate", account: step.account })
          }
        />
      );
    case "reset":
      return <ResetForm account={step.account} onReset={showAccess} />;
    case "deactivate":
      return <DeactivateForm account={step.account} onDeactivated={onClose} />;
  }
}

const usernameProps = {
  label: "Usuário",
  name: "username",
  autoComplete: "off",
  autoCapitalize: "none",
  autoCorrect: "off",
  spellCheck: false,
};

function ProvisionalPasswordField({ error }: { error?: string }) {
  return (
    <Field
      label="Senha provisória"
      name="provisionalPassword"
      hint="Deixe vazia para o sistema sortear. Ela só vale até o primeiro acesso."
      autoComplete="off"
      autoCapitalize="none"
      autoCorrect="off"
      spellCheck={false}
      error={error}
    />
  );
}

function CreateForm({
  onCreated,
}: {
  onCreated: (access: AccountAccess) => void;
}) {
  const create = useCreateAccount();
  const fields = fieldErrors(create.error);
  const [role, setRole] = useState<Account["role"]>("EMPLOYEE");
  const [name, setName] = useState("");
  const [surname, setSurname] = useState("");
  const [typedUsername, setTypedUsername] = useState<string | null>(null);
  const isEmployee = role === "EMPLOYEE";
  const username =
    typedUsername ?? (isEmployee ? suggestUsername(name, surname) : "");

  return (
    <DialogForm
      error={create.error}
      fields={[
        ...(isEmployee ? ["name", "fixedDayOff"] : []),
        "username",
        "provisionalPassword",
      ]}
      isPending={create.isPending}
      submitLabel="Criar conta"
      pendingLabel="Criando…"
      onSubmit={(data) =>
        create.mutate(
          {
            role,
            username,
            name: isEmployee ? name : undefined,
            fixedDayOff: isEmployee ? fixedDayOffOf(data) : undefined,
            provisionalPassword: String(data.get("provisionalPassword")),
          },
          { onSuccess: onCreated },
        )
      }
    >
      <ChoiceGroup
        legend="Tipo de conta"
        name="role"
        value={role}
        options={[
          { value: "EMPLOYEE", label: roleLabels.EMPLOYEE },
          { value: "ADMIN", label: roleLabels.ADMIN },
          { value: "HR", label: roleLabels.HR },
        ]}
        onValueChange={(value) => {
          setRole(value);
          // Os erros eram dos campos do outro tipo.
          if (!create.isPending) {
            create.reset();
          }
        }}
      />
      {isEmployee ? (
        <div className="grid items-start gap-4 sm:grid-cols-2">
          <Field
            label="Nome"
            name="name"
            hint="Aparece na escala."
            autoComplete="off"
            value={name}
            onChange={(event) => setName(event.target.value)}
            error={fields.name}
          />
          <Field
            label="Sobrenome"
            name="surname"
            hint="Só para sugerir o usuário."
            autoComplete="off"
            value={surname}
            onChange={(event) => setSurname(event.target.value)}
          />
        </div>
      ) : (
        <p className="text-muted-foreground">
          {role === "ADMIN"
            ? "Cuida da escala e das contas e não aparece na escala."
            : "Vê toda a escala, as contas e o histórico, sem mudar nada, e não aparece na escala."}
        </p>
      )}
      {isEmployee && (
        <FixedDayOffField defaultValue={null} error={fields.fixedDayOff} />
      )}
      <Field
        {...usernameProps}
        placeholder={isEmployee ? "nome.sobrenome" : undefined}
        value={username}
        onChange={(event) => setTypedUsername(event.target.value)}
        error={fields.username}
      />
      <ProvisionalPasswordField error={fields.provisionalPassword} />
    </DialogForm>
  );
}

function FixedDayOffField({
  defaultValue,
  error,
}: {
  defaultValue: Weekday | null;
  error?: string;
}) {
  const id = useId();
  return (
    <div>
      <SelectRow
        label="Folga fixa"
        name="fixedDayOff"
        defaultValue={defaultValue ?? ""}
        aria-describedby={`${id}-hint${error ? ` ${id}-error` : ""}`}
        aria-invalid={error ? true : undefined}
      >
        <option value="">Nenhuma</option>
        {weekdays.map((day) => (
          <option key={day} value={day}>
            {capitalize(weekdayNames[day])}
          </option>
        ))}
      </SelectRow>
      <p id={`${id}-hint`} className="mt-1.5 text-sm text-muted-foreground">
        Só vale com a folga fixa ligada. Muda os rascunhos a partir de hoje; os
        meses publicados não mudam.
      </p>
      {error && (
        <p id={`${id}-error`} className="mt-1.5 font-medium text-danger">
          {error}
        </p>
      )}
    </div>
  );
}

function fixedDayOffOf(data: FormData) {
  return (String(data.get("fixedDayOff") ?? "") || null) as Weekday | null;
}

/** Primeiro nome e último sobrenome, sem acentos: "José Carlos" e "da Conceição" viram "jose.conceicao". */
function suggestUsername(name: string, surname: string) {
  const words = (text: string) =>
    text
      .normalize("NFD")
      .toLowerCase()
      .replace(/[^a-z0-9\s]/g, "")
      .split(/\s+/)
      .filter(Boolean);
  return [words(name)[0], words(surname).at(-1)].filter(Boolean).join(".");
}

function Access({
  access: { account, provisionalPassword },
}: {
  access: AccountAccess;
}) {
  const [copyResult, setCopyResult] = useState("");

  async function copy() {
    try {
      await navigator.clipboard.writeText(
        `Usuário: ${account.username}\nSenha provisória: ${provisionalPassword}`,
      );
      setCopyResult("Copiado.");
    } catch {
      // O navegador só permite copiar em endereços seguros.
      setCopyResult("Não foi possível copiar. Selecione e copie à mão.");
    }
  }

  return (
    <>
      <dl className="mt-5 grid gap-2.5 rounded-[20px] bg-muted px-5 py-4.5">
        <AccessItem label="Usuário" value={account.username} />
        <AccessItem label="Senha provisória" value={provisionalPassword} />
      </dl>
      <p className="mt-4 text-muted-foreground">
        Anote ou envie agora: a senha não aparece de novo. No próximo acesso, a
        pessoa cria a própria senha.
      </p>
      <p role="status" className="mt-2 font-medium">
        {copyResult}
      </p>
      <DialogActions>
        <DialogClose render={<Button variant="secondary" />}>
          Concluir
        </DialogClose>
        {/* Fica onde estava o botão de envio: um clique duplo nele não pode fechar a janela. */}
        <Button autoFocus onClick={copy}>
          Copiar acesso
        </Button>
      </DialogActions>
    </>
  );
}

function AccessItem({ label, value }: { label: string; value: string }) {
  return (
    <div>
      <dt className="text-muted-foreground">{label}</dt>
      <dd className="text-xl font-semibold wrap-anywhere select-all">
        {value}
      </dd>
    </div>
  );
}

function EditForm({
  account,
  onSaved,
  onDeactivate,
}: {
  account: ManagedAccount;
  onSaved: () => void;
  onDeactivate: () => void;
}) {
  const update = useUpdateAccount(account);
  const fields = fieldErrors(update.error);
  const isOwn = useAccount().id === account.id;
  const isEmployee = account.role === "EMPLOYEE";

  return (
    <DialogForm
      error={update.error}
      fields={[...(isEmployee ? ["name", "fixedDayOff"] : []), "username"]}
      isPending={update.isPending}
      submitLabel="Salvar"
      pendingLabel="Salvando…"
      onSubmit={(data) =>
        update.mutate(
          {
            username: String(data.get("username")),
            name: isEmployee ? String(data.get("name")) : undefined,
            fixedDayOff: isEmployee ? fixedDayOffOf(data) : undefined,
          },
          { onSuccess: onSaved },
        )
      }
    >
      {isEmployee && (
        <Field
          label="Nome na escala"
          name="name"
          autoComplete="off"
          defaultValue={account.name ?? ""}
          error={fields.name}
        />
      )}
      {isEmployee && (
        <FixedDayOffField
          defaultValue={account.fixedDayOff}
          error={fields.fixedDayOff}
        />
      )}
      <Field
        {...usernameProps}
        hint={
          isOwn
            ? "É com ele que você entra."
            : "É com ele que a pessoa entra. Se mudar, avise."
        }
        defaultValue={account.username}
        error={fields.username}
      />
      {!isOwn && (
        <Button
          variant="link"
          className="justify-self-start text-danger"
          onClick={() => {
            if (!update.isPending) {
              onDeactivate();
            }
          }}
        >
          Desativar conta
        </Button>
      )}
    </DialogForm>
  );
}

function ResetForm({
  account,
  onReset,
}: {
  account: ManagedAccount;
  onReset: (access: AccountAccess) => void;
}) {
  const reset = useResetPassword(account);
  return (
    <DialogForm
      error={reset.error}
      fields={["provisionalPassword"]}
      isPending={reset.isPending}
      submitLabel="Criar senha"
      pendingLabel="Criando…"
      onSubmit={(data) =>
        reset.mutate(String(data.get("provisionalPassword")), {
          onSuccess: onReset,
        })
      }
    >
      <ProvisionalPasswordField
        error={fieldErrors(reset.error).provisionalPassword}
      />
      <p className="text-muted-foreground">
        A senha atual deixa de funcionar, e a conta sai de todos os aparelhos.
      </p>
    </DialogForm>
  );
}

function DeactivateForm({
  account,
  onDeactivated,
}: {
  account: ManagedAccount;
  onDeactivated: () => void;
}) {
  const deactivate = useDeactivateAccount(account);
  return (
    <DialogForm
      error={deactivate.error}
      isPending={deactivate.isPending}
      submitLabel="Desativar"
      pendingLabel="Desativando…"
      focusCancel
      onSubmit={() =>
        deactivate.mutate(undefined, { onSuccess: onDeactivated })
      }
    >
      <p className="text-muted-foreground">
        {account.role === "EMPLOYEE"
          ? "A pessoa deixa de entrar agora e sai da escala a partir de amanhã e da ordem do plantão. Os dias que já passaram continuam no histórico."
          : "Esta conta deixa de entrar agora."}{" "}
        Você pode reativar depois.
      </p>
    </DialogForm>
  );
}
