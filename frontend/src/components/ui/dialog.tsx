"use client";

import { Dialog as DialogPrimitive } from "@base-ui/react/dialog";
import type { ComponentProps, ReactNode } from "react";

export const Dialog = DialogPrimitive.Root;
export const DialogTrigger = DialogPrimitive.Trigger;
export const DialogClose = DialogPrimitive.Close;

type DialogContentProps = {
  title: string;
  description?: string;
  /** Quem recebe o foco ao fechar, quando não é o botão que abriu. */
  finalFocus?: ComponentProps<typeof DialogPrimitive.Popup>["finalFocus"];
  children: ReactNode;
};

export function DialogContent({
  title,
  description,
  finalFocus,
  children,
}: DialogContentProps) {
  return (
    <DialogPrimitive.Portal>
      <DialogPrimitive.Backdrop className="fixed inset-0 z-50 bg-[#0c1024]/45 transition-opacity duration-200 data-ending-style:opacity-0 data-starting-style:opacity-0" />
      <DialogPrimitive.Popup
        finalFocus={finalFocus}
        className="fixed top-1/2 left-1/2 z-50 max-h-[calc(100dvh-24px)] w-112.5 max-w-[calc(100vw-24px)] -translate-1/2 overflow-auto rounded-[28px] bg-card p-7 shadow-2xl transition duration-200 data-ending-style:opacity-0 data-starting-style:translate-y-[calc(-50%+8px)] data-starting-style:opacity-0"
      >
        <DialogPrimitive.Title className="text-[1.375rem]">
          {title}
        </DialogPrimitive.Title>
        {description && (
          <DialogPrimitive.Description className="mt-1 text-muted-foreground">
            {description}
          </DialogPrimitive.Description>
        )}
        {children}
      </DialogPrimitive.Popup>
    </DialogPrimitive.Portal>
  );
}

export function DialogActions({ children }: { children: ReactNode }) {
  return <div className="mt-7 flex justify-end gap-2.5">{children}</div>;
}
