import { cn } from "cn";

import type { AssignmentStatus, Day } from "@/lib/months";
import { statusOf } from "@/lib/schedule";

/** Situação de uma pessoa ou, com PARTIAL, de uma equipe em que só alguns trabalham. */
export type DotStatus = AssignmentStatus | "PARTIAL";

const styles: Record<DotStatus, string> = {
  WORK: "rounded-full bg-success",
  OFF: "rounded-full border-[2.5px] border-danger bg-card",
  VACATION: "rotate-45 rounded-[2px] bg-vacation",
  ABSENCE: "rounded-[2px] border-[2.5px] border-muted-foreground bg-card",
  PARTIAL:
    "rounded-full border-[2.5px] border-danger border-l-success bg-linear-to-r from-success from-50% to-card to-50%",
};

/** Cada situação tem uma forma, para não depender só da cor. */
export function StatusDot({
  status,
  className,
}: {
  status: DotStatus;
  className?: string;
}) {
  return (
    <span
      aria-hidden
      className={cn(
        "inline-block size-2.75 shrink-0",
        styles[status],
        className,
      )}
    />
  );
}

/** Situação da pessoa no dia ou, sem pessoa, da equipe toda. */
export function dotStatusOf(
  day: Day,
  person: number | null,
): DotStatus | undefined {
  if (person !== null) {
    return statusOf(day, person);
  }
  const working = day.assignments.filter(({ status }) => status === "WORK");
  if (day.assignments.length === 0) {
    return undefined;
  }
  if (working.length === 0) {
    return "OFF";
  }
  return working.length === day.assignments.length ? "WORK" : "PARTIAL";
}
