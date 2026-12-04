import type { Metadata } from "next";

import { AdminOnly } from "@/components/admin-only";
import { ResetOnHide } from "@/components/reset-on-hide";

import { Accounts } from "./accounts";

export const metadata: Metadata = { title: "Gerência" };

export default function AdminPage() {
  return (
    <AdminOnly>
      <ResetOnHide>
        <Accounts />
      </ResetOnHide>
    </AdminOnly>
  );
}
