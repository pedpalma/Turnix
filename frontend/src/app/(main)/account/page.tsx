import type { Metadata } from "next";

import { brand } from "@/brand";
import { PasswordForm } from "@/components/password-form";
import { ResetOnHide } from "@/components/reset-on-hide";
import { Panel } from "@/components/ui/panel";
import { appVersion } from "@/lib/version";

import { AccountHeading } from "./account-heading";
import { CalendarLink } from "./calendar-link";
import { MonthCount } from "./month-count";
import { RecentChanges } from "./recent-changes";

export const metadata: Metadata = { title: "Sua conta" };

export default function AccountPage() {
  return (
    <>
      <AccountHeading />
      <div className="grid grid-cols-1 items-start gap-5 lg:grid-cols-2">
        <div className="grid grid-cols-1 gap-5">
          <MonthCount />
          <RecentChanges />
        </div>
        <div className="grid grid-cols-1 gap-5">
          <Panel>
            <h2 className="mb-4">Trocar senha</h2>
            <ResetOnHide>
              <PasswordForm askCurrent submitLabel="Trocar senha" />
            </ResetOnHide>
          </Panel>
          <CalendarLink />
        </div>
      </div>
      <p className="mt-8 text-center text-sm text-muted-foreground">
        {brand.name} {appVersion}
      </p>
    </>
  );
}
