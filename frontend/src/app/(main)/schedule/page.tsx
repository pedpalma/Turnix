import type { Metadata } from "next";
import { Suspense } from "react";

import { Loading } from "@/components/loading";

import { Schedule } from "./schedule";

export const metadata: Metadata = { title: "Escala" };

export default function SchedulePage() {
  return (
    <Suspense fallback={<Loading />}>
      <Schedule />
    </Suspense>
  );
}
