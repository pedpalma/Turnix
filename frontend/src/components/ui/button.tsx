import { Button as ButtonPrimitive } from "@base-ui/react/button";
import { cva, type VariantProps } from "class-variance-authority";
import { cn } from "cn";

/** Também para links com a aparência de um botão. */
export const buttonVariants = cva(
  "inline-flex shrink-0 items-center justify-center gap-2 font-semibold whitespace-nowrap transition-colors data-disabled:opacity-40",
  {
    variants: {
      variant: {
        primary:
          "min-h-11.5 rounded-full bg-primary px-5.5 text-primary-foreground not-data-disabled:hover:bg-primary-hover",
        secondary:
          "min-h-11.5 rounded-full bg-muted px-5.5 not-data-disabled:hover:bg-border",
        link: "min-h-10 text-link not-data-disabled:hover:underline",
        icon: "size-11.5 rounded-full bg-card not-data-disabled:hover:bg-link-soft not-data-disabled:hover:text-link",
      },
    },
    defaultVariants: { variant: "primary" },
  },
);

type ButtonProps = Omit<ButtonPrimitive.Props, "className"> &
  VariantProps<typeof buttonVariants> & { className?: string };

export function Button({ className, variant, ...props }: ButtonProps) {
  return (
    <ButtonPrimitive
      className={cn(buttonVariants({ variant }), className)}
      {...props}
    />
  );
}
