import type { Metadata } from "next";
import { notFound } from "next/navigation";

import { ThemeToggle } from "@/components/theme-toggle";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { ChoiceGroup } from "@/components/ui/choice-group";
import {
  Dialog,
  DialogActions,
  DialogClose,
  DialogContent,
  DialogTrigger,
} from "@/components/ui/dialog";
import { Field } from "@/components/ui/field";
import { Panel } from "@/components/ui/panel";
import { Select } from "@/components/ui/select";

export const metadata: Metadata = { title: "Componentes" };

/** Referência visual dos componentes. Não existe na versão publicada. */
export default function CatalogPage() {
  if (
    process.env.NODE_ENV === "production" &&
    process.env.ENABLE_CATALOG !== "true"
  ) {
    notFound();
  }

  return (
    <main className="mx-auto grid max-w-310 gap-5 px-4 py-6 md:px-7">
      <div className="flex items-center justify-between">
        <h1>Componentes</h1>
        <ThemeToggle />
      </div>

      <Panel>
        <h2>Botões</h2>
        <div className="mt-4 flex flex-wrap items-center gap-3">
          <Button>Salvar</Button>
          <Button variant="secondary">Cancelar</Button>
          <Button variant="link">Ver histórico</Button>
          <Button disabled>Indisponível</Button>
        </div>
      </Panel>

      <Panel>
        <h2>Etiquetas</h2>
        <div className="mt-4 flex flex-wrap gap-2">
          <Badge>Ausência</Badge>
          <Badge tone="info">Plantão</Badge>
          <Badge tone="success">Trabalha</Badge>
          <Badge tone="danger">Folga</Badge>
          <Badge tone="warning">Feriado</Badge>
          <Badge tone="vacation">Férias</Badge>
        </div>
      </Panel>

      <Panel>
        <h2>Campos</h2>
        <div className="mt-4 grid gap-4 md:grid-cols-2">
          <Field
            label="Usuário"
            name="username"
            placeholder="nome.sobrenome"
            hint="Use letras minúsculas."
          />
          <Field
            label="Nome"
            name="name"
            defaultValue="Ana"
            error="Já existe uma pessoa com este nome."
          />
          <Select aria-label="Pessoa">
            <option>Ana</option>
            <option>Bia</option>
          </Select>
          <ChoiceGroup
            legend="Tipo de conta"
            name="role"
            defaultValue="EMPLOYEE"
            options={[
              { value: "EMPLOYEE", label: "Funcionário" },
              { value: "ADMIN", label: "Administrador" },
            ]}
          />
        </div>
      </Panel>

      <Panel>
        <h2>Janela</h2>
        <div className="mt-4">
          <Dialog>
            <DialogTrigger render={<Button variant="secondary" />}>
              Abrir janela
            </DialogTrigger>
            <DialogContent
              title="Publicar o mês?"
              description="A equipe passa a ver a escala."
            >
              <DialogActions>
                <DialogClose render={<Button variant="secondary" />}>
                  Voltar
                </DialogClose>
                <DialogClose render={<Button />}>Publicar</DialogClose>
              </DialogActions>
            </DialogContent>
          </Dialog>
        </div>
      </Panel>
    </main>
  );
}
