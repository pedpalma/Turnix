import { Button as ButtonPrimitive } from "@base-ui/react/button";
import { cva, type VariantProps } from "class-variance-authority";
import { cn } from "cn";

const buttonVariants = cva(
  "inline-flex shrink-0 items-center justify-center gap-2 font-semibold whitespace-nowrap transition-colors disabled:opacity-40",
  {
    variants: {
      variant: {
        primary:
          "min-h-11.5 rounded-full bg-primary px-5.5 text-primary-foreground not-disabled:hover:bg-primary-hover",
        secondary:
          "min-h-11.5 rounded-full bg-muted px-5.5 not-disabled:hover:bg-border",
        link: "min-h-10 text-link not-disabled:hover:underline",
        icon: "size-11.5 rounded-full bg-card not-disabled:hover:bg-link-soft not-disabled:hover:text-link",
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
