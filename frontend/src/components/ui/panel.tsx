import { cn } from "cn";
import type { ComponentProps } from "react";

export function Panel({ className, ...props }: ComponentProps<"section">) {
  return (
    <section
      className={cn(
        "rounded-3xl bg-card p-5 md:rounded-[26px] md:px-6.5 md:py-6",
        className,
      )}
      {...props}
    />
  );
}
