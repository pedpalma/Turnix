import type { Metadata } from "next";

import { ResetOnHide } from "@/components/reset-on-hide";

import { Swaps } from "./swaps";

export const metadata: Metadata = { title: "Trocas" };

export default function SwapsPage() {
  return (
    <ResetOnHide>
      <Swaps />
    </ResetOnHide>
  );
}
