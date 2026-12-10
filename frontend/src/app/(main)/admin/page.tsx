import type { Metadata } from "next";

import { AdminOnly } from "@/components/admin-only";
import { ResetOnHide } from "@/components/reset-on-hide";

import { Accounts } from "./accounts";
import { Backup } from "./backup";
import { FixedDaysOff } from "./fixed-days-off";
import { Holidays } from "./holidays";
import { Months } from "./months";
import { OnCallRotation } from "./on-call-rotation";

export const metadata: Metadata = { title: "Gerência" };

export default function AdminPage() {
  return (
    <AdminOnly>
      <ResetOnHide>
        <Accounts />
        <div className="mt-5 grid items-start gap-5 md:grid-cols-2">
          <div className="grid gap-5">
            <Months />
            <OnCallRotation />
            <FixedDaysOff />
          </div>
          <div className="grid gap-5">
            <Holidays />
            <Backup />
          </div>
        </div>
      </ResetOnHide>
    </AdminOnly>
  );
}
