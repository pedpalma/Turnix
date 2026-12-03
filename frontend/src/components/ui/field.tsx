import { Field as FieldPrimitive } from "@base-ui/react/field";
import { Input } from "@base-ui/react/input";
import type { ComponentProps } from "react";

type FieldProps = Omit<ComponentProps<"input">, "className" | "ref"> & {
  label: string;
  hint?: string;
  error?: string;
};

/** Campo de texto com rótulo, dica e erro já ligados entre si para leitores de tela. */
export function Field({ label, hint, error, ...props }: FieldProps) {
  return (
    <FieldPrimitive.Root invalid={Boolean(error)}>
      <FieldPrimitive.Label className="mb-1.5 block font-medium">
        {label}
      </FieldPrimitive.Label>
      <Input
        className="h-12.5 w-full rounded-[15px] border border-input bg-card px-4 placeholder:text-muted-foreground disabled:opacity-40 data-invalid:border-danger"
        {...props}
      />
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
