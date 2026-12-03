"use client";

import { Button } from "@/components/ui/button";
import { FormError } from "@/components/ui/form-error";
import { useLogout } from "@/lib/session";

type LogoutButtonProps = Pick<
  React.ComponentProps<typeof Button>,
  "variant" | "className"
>;

export function LogoutButton(props: LogoutButtonProps) {
  const logout = useLogout();
  return (
    <div>
      <Button
        {...props}
        onClick={() => {
          if (!logout.isPending) {
            logout.mutate();
          }
        }}
      >
        {logout.isPending ? "Saindo…" : "Sair"}
      </Button>
      <FormError error={logout.error} />
    </div>
  );
}
