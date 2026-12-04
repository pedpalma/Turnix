import { cn } from "cn";
import { ChevronDown } from "lucide-react";
import type { ComponentProps } from "react";

/** Lista do próprio navegador, que no celular abre o seletor do aparelho. */
export function Select({ className, ...props }: ComponentProps<"select">) {
  return (
    <div className={cn("relative", className)}>
      <select
        className="h-11.5 w-full appearance-none truncate rounded-[15px] border border-input bg-card pr-10 pl-4"
        {...props}
      />
      <ChevronDown
        aria-hidden
        className="pointer-events-none absolute top-1/2 right-3.5 size-4.5 -translate-y-1/2 text-muted-foreground"
      />
    </div>
  );
}

/** Lista com o rótulo ao lado, para janelas com várias escolhas curtas. */
export function SelectRow({
  label,
  ...props
}: { label: string } & ComponentProps<"select">) {
  return (
    <label className="flex items-center justify-between gap-4">
      <span className="min-w-0 wrap-anywhere">{label}</span>
      <Select className="w-44 shrink-0 max-md:w-38" {...props} />
    </label>
  );
}
