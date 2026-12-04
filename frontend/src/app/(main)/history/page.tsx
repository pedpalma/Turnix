import type { Metadata } from "next";

import { ResetOnHide } from "@/components/reset-on-hide";

import { History } from "./history";

export const metadata: Metadata = { title: "Histórico" };

export default function HistoryPage() {
  return (
    <ResetOnHide>
      <History />
    </ResetOnHide>
  );
}
