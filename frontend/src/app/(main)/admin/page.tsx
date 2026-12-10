import type { Metadata } from "next";
import { Suspense } from "react";

import { AdminOnly } from "@/components/admin-only";
import { Loading } from "@/components/loading";
import { ResetOnHide } from "@/components/reset-on-hide";

import { Management } from "./management";

export const metadata: Metadata = { title: "Gerência" };

export default function AdminPage() {
  return (
    <AdminOnly>
      <ResetOnHide>
        <Suspense fallback={<Loading />}>
          <Management />
        </Suspense>
      </ResetOnHide>
    </AdminOnly>
  );
}
