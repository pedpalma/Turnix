"use client";

import { usePathname, useRouter, useSearchParams } from "next/navigation";

import { ChoiceGroup } from "@/components/ui/choice-group";

import { Accounts } from "./accounts";
import { Audit } from "./audit";
import { Backup } from "./backup";
import { FixedDaysOff } from "./fixed-days-off";
import { Holidays } from "./holidays";
import { Months } from "./months";
import { OnCallRotation } from "./on-call-rotation";

type Section = "team" | "audit";

/** A Gerência, em duas seções: equipe e escala, e auditoria. A seção fica no endereço. */
export function Management() {
  const router = useRouter();
  const pathname = usePathname();
  const section: Section =
    useSearchParams().get("section") === "audit" ? "audit" : "team";

  return (
    <>
      <div className="mb-6 flex flex-wrap items-center justify-between gap-x-5 gap-y-3">
        <h1>Gerência</h1>
        <ChoiceGroup
          legend="Seção"
          hideLegend
          name="admin-section"
          value={section}
          options={[
            { value: "team", label: "Equipe e escala" },
            { value: "audit", label: "Auditoria" },
          ]}
          onValueChange={(value) =>
            router.replace(
              value === "audit" ? `${pathname}?section=audit` : pathname,
              { scroll: false },
            )
          }
        />
      </div>
      {section === "audit" ? (
        <Audit />
      ) : (
        <>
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
        </>
      )}
    </>
  );
}
