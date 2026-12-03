import type { Metadata } from "next";

import { PasswordForm } from "@/components/password-form";
import { ResetOnHide } from "@/components/reset-on-hide";
import { Panel } from "@/components/ui/panel";

import { AccountHeading } from "./account-heading";

export const metadata: Metadata = { title: "Sua conta" };

export default function AccountPage() {
  return (
    <>
      <AccountHeading />
      <Panel className="max-w-145">
        <h2 className="mb-4">Trocar senha</h2>
        <ResetOnHide>
          <PasswordForm askCurrent submitLabel="Trocar senha" />
        </ResetOnHide>
      </Panel>
    </>
  );
}
