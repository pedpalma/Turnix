"use client";

import { useState, type ComponentProps } from "react";

import { Button } from "@/components/ui/button";
import { Field } from "@/components/ui/field";

type PasswordFieldProps = Omit<ComponentProps<typeof Field>, "type" | "action">;

export function PasswordField(props: PasswordFieldProps) {
  const [visible, setVisible] = useState(false);
  return (
    <Field
      {...props}
      type={visible ? "text" : "password"}
      autoCapitalize="none"
      autoCorrect="off"
      spellCheck={false}
      action={
        <Button variant="link" onClick={() => setVisible(!visible)}>
          {visible ? "Ocultar" : "Mostrar"}
          <span className="sr-only"> {props.label.toLowerCase()}</span>
        </Button>
      }
    />
  );
}
