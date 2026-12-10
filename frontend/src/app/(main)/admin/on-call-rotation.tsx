"use client";

import { ChevronDown, ChevronUp, X, type LucideIcon } from "lucide-react";
import { useRef, useState, type RefObject } from "react";

import { Loading, LoadError } from "@/components/loading";
import { useAccount } from "@/components/session-gate";
import { Button } from "@/components/ui/button";
import { FormError } from "@/components/ui/form-error";
import { Panel } from "@/components/ui/panel";
import { Select } from "@/components/ui/select";
import { formatDay } from "@/lib/dates";
import { useFocusFallback } from "@/lib/focus-fallback";
import {
  useChangeOnCallRotation,
  useOnCallRotation,
  type OnCallRotation as Rotation,
} from "@/lib/on-call";

export function OnCallRotation() {
  const {
    data: rotation,
    errorUpdateCount,
    isFetching,
    refetch,
  } = useOnCallRotation();
  const headingRef = useRef<HTMLHeadingElement>(null);

  return (
    <Panel>
      <h2 ref={headingRef} tabIndex={-1} className="flex min-h-10 items-center">
        Ordem do plantão
      </h2>
      {rotation ? (
        <RotationEditor rotation={rotation} headingRef={headingRef} />
      ) : errorUpdateCount > 0 ? (
        <LoadError
          isRetrying={isFetching}
          onRetry={() => refetch({ cancelRefetch: false })}
        />
      ) : (
        <Loading />
      )}
    </Panel>
  );
}

type RotationEditorProps = {
  rotation: Rotation;
  headingRef: RefObject<HTMLElement | null>;
};

function RotationEditor({
  rotation: { changesFrom, turns, available },
  headingRef,
}: RotationEditorProps) {
  const focusFallback = useFocusFallback(headingRef);
  const change = useChangeOnCallRotation();
  const canEdit = useAccount().role === "ADMIN";
  const [chosen, setChosen] = useState<number | null>(null);
  const order = turns.map(({ employeeId }) => employeeId);
  // Quem estava escolhido pode ter acabado de entrar na ordem ou sair da equipe.
  const selected =
    available.find(({ employeeId }) => employeeId === chosen) ?? available[0];

  function save(employeeIds: number[]) {
    if (!change.isPending) {
      change.mutate({ seenEmployeeIds: order, employeeIds });
    }
  }

  function swap(index: number, other: number) {
    const next = [...order];
    [next[index], next[other]] = [next[other], next[index]];
    save(next);
  }

  return (
    <div {...focusFallback}>
      <p className="text-muted-foreground">
        Uma semana de cada, de segunda a domingo. Mudanças valem a partir de
        segunda, {formatDay(changesFrom)}.
      </p>
      <FormError error={change.error} />
      {turns.length === 0 ? (
        <p className="mt-4">Ninguém está no plantão ainda.</p>
      ) : (
        <ol className="mt-2 divide-y">
          {turns.map(({ employeeId, name, nextWeek }, index) => (
            <li key={employeeId} className="flex items-center gap-2 py-3.5">
              <div className="min-w-0 flex-1">
                <p className="font-semibold break-words">{name}</p>
                <p className="text-muted-foreground">
                  Próximo: {formatDay(nextWeek)}
                </p>
              </div>
              {canEdit && (
                <>
                  <OrderButton
                    icon={ChevronUp}
                    label={`Subir ${name}`}
                    disabled={index === 0}
                    onClick={() => swap(index, index - 1)}
                  />
                  <OrderButton
                    icon={ChevronDown}
                    label={`Descer ${name}`}
                    disabled={index === turns.length - 1}
                    onClick={() => swap(index, index + 1)}
                  />
                  <OrderButton
                    icon={X}
                    label={`Tirar ${name} do plantão`}
                    disabled={turns.length === 1}
                    onClick={() =>
                      save(order.filter((id) => id !== employeeId))
                    }
                  />
                </>
              )}
            </li>
          ))}
        </ol>
      )}
      {canEdit && selected && (
        <form
          className="mt-3.5 flex gap-2.5"
          onSubmit={(event) => {
            event.preventDefault();
            save([...order, selected.employeeId]);
          }}
        >
          <Select
            aria-label="Pessoa para incluir no plantão"
            className="min-w-0 flex-1"
            value={selected.employeeId}
            onChange={(event) => setChosen(Number(event.target.value))}
          >
            {available.map(({ employeeId, name }) => (
              <option key={employeeId} value={employeeId}>
                {name}
              </option>
            ))}
          </Select>
          <Button type="submit" variant="secondary">
            Incluir
          </Button>
        </form>
      )}
    </div>
  );
}

type OrderButtonProps = {
  icon: LucideIcon;
  label: string;
  disabled: boolean;
  onClick: () => void;
};

function OrderButton({ icon: Icon, label, ...props }: OrderButtonProps) {
  return (
    <Button
      variant="icon"
      className="size-10 bg-muted"
      aria-label={label}
      // Quem chega ao topo pelo teclado continua no mesmo botão.
      focusableWhenDisabled
      {...props}
    >
      <Icon aria-hidden className="size-5" />
    </Button>
  );
}
