import { Field as FieldPrimitive } from "@base-ui/react/field";
import { Input } from "@base-ui/react/input";
import { cn } from "cn";
import type { ComponentProps, ReactNode } from "react";

type FieldProps = Omit<ComponentProps<"input">, "className" | "ref"> & {
  label: string;
  hint?: string;
  error?: string;
  /** Botão mostrado dentro do campo, à direita. */
  action?: ReactNode;
};

/** Campo de texto com rótulo, dica e erro já ligados entre si para leitores de tela. */
export function Field({ label, hint, error, action, ...props }: FieldProps) {
  return (
    <FieldPrimitive.Root invalid={Boolean(error)}>
      <FieldPrimitive.Label className="mb-1.5 block font-medium">
        {label}
      </FieldPrimitive.Label>
      <div className="relative">
        <Input
          className={cn(
            "h-12.5 w-full rounded-[15px] border border-input bg-card px-4 placeholder:text-muted-foreground disabled:opacity-40 data-invalid:border-danger",
            action && "pr-24",
          )}
          {...props}
        />
        {action && (
          <div className="absolute inset-y-0 right-4 flex items-center">
            {action}
          </div>
        )}
      </div>
      {hint && (
        <FieldPrimitive.Description className="mt-1.5 text-sm text-muted-foreground">
          {hint}
        </FieldPrimitive.Description>
      )}
      <FieldPrimitive.Error
        match={Boolean(error)}
        className="mt-1.5 font-medium text-danger"
      >
        {error}
      </FieldPrimitive.Error>
    </FieldPrimitive.Root>
  );
}
