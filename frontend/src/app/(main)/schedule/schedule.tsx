"use client";

import { ChevronLeft, ChevronRight } from "lucide-react";
import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useEffect, useRef, useState, type RefObject } from "react";

import { Loading, LoadError } from "@/components/loading";
import { PublishMonthDialog } from "@/components/publish-month-dialog";
import { useAccount } from "@/components/session-gate";
import { useSpecialDaysEdits } from "@/components/special-days-edits";
import { Button, buttonVariants } from "@/components/ui/button";
import { ChoiceGroup } from "@/components/ui/choice-group";
import { Panel } from "@/components/ui/panel";
import { Select } from "@/components/ui/select";
import { formatMonth, formatMonthName } from "@/lib/dates";
import { useFocusFallback } from "@/lib/focus-fallback";
import { useMonth, useMonths, type Month } from "@/lib/months";
import { defaultMonth } from "@/lib/schedule";
import { useToday } from "@/lib/today";

import { Calendar } from "./calendar";
import { DayDetails } from "./day-details";
import { OtherMonths } from "./other-months";
import { ChangePeriod } from "./change-period";
import { SpecialDays } from "./special-days";
import { UnsavedChanges } from "./unsaved-changes";

export function Schedule() {
  const today = useToday();
  const requested = useSearchParams().get("month");
  const { role } = useAccount();
  const { data, errorUpdateCount, isFetching, refetch } = useMonths();

  if (!data || !today) {
    return errorUpdateCount > 0 ? (
      <LoadError
        isRetrying={isFetching}
        onRetry={() => refetch({ cancelRefetch: false })}
      />
    ) : (
      <Loading />
    );
  }

  const { months } = data;
  const current =
    months.find(({ month }) => month === requested)?.month ??
    defaultMonth(
      months.map(({ month }) => month),
      today,
    );
  if (!current) {
    return (
      <>
        <h1>Escala</h1>
        <Panel className="mt-6">
          {role === "ADMIN" ? (
            <p>
              Nenhum mês foi criado ainda. Crie o primeiro na{" "}
              <Link
                href="/admin"
                className="font-semibold text-link hover:underline"
              >
                Gerência
              </Link>
              .
            </p>
          ) : role === "HR" ? (
            <p>Nenhum mês foi criado ainda.</p>
          ) : (
            <p>Nenhum mês foi publicado ainda.</p>
          )}
        </Panel>
      </>
    );
  }
  return <MonthView months={months} current={current} today={today} />;
}

const monthNames = Array.from({ length: 12 }, (_, index) =>
  formatMonthName(`2030-${String(index + 1).padStart(2, "0")}-01`),
);

type MonthViewProps = { months: Month[]; current: string; today: string };

function MonthView({ months, current, today }: MonthViewProps) {
  const router = useRouter();
  const { employeeId: ownEmployeeId, role } = useAccount();
  const isAdmin = role === "ADMIN";
  const {
    data: month,
    errorUpdateCount,
    isFetching,
    refetch,
  } = useMonth(current);
  const [view, setView] = useState<"month" | "special-days">("month");
  const edits = useSpecialDaysEdits();
  // Pessoa escolhida no filtro, ou null para a equipe toda.
  const [chosenPerson, setChosenPerson] = useState<number | null>(null);
  const [chosenDate, setChosenDate] = useState<string | null>(null);
  // O Next mantém a página montada ao sair dela. Quem volta começa pelo dia de hoje, ou pelo do endereço.
  useEffect(() => () => setChosenDate(null), []);
  const requestedDay = useSearchParams().get("day");
  const [shownRequest, setShownRequest] = useState<string | null>(null);
  if (requestedDay !== shownRequest) {
    setShownRequest(requestedDay);
    if (requestedDay) {
      setChosenDate(requestedDay);
      setView("month");
    }
  }
  const headingRef = useRef<HTMLHeadingElement>(null);
  const focusFallback = useFocusFallback(headingRef);

  const index = months.findIndex((item) => item.month === current);
  // Quem estava escolhido pode não fazer parte da equipe neste mês.
  const person =
    month?.people.find(({ employeeId }) => employeeId === chosenPerson)
      ?.employeeId ?? null;
  const day =
    month?.days.find(({ date }) => date === chosenDate) ??
    month?.days.find(({ date }) => date === today) ??
    month?.days[0];

  function goTo(offset: number) {
    const target = months[index + offset];
    if (target) {
      router.push(`/schedule?month=${target.month}`, { scroll: false });
    }
  }

  return (
    <div {...focusFallback}>
      <div className="mb-5 flex flex-wrap items-center gap-2.5 md:mb-6">
        <h1
          ref={headingRef}
          tabIndex={-1}
          className="mr-auto max-md:text-[clamp(1.25rem,5.8vw,1.6875rem)] md:mr-3.5"
          aria-label={formatMonth(current)}
        >
          {/* Em telas largas, o título reserva a largura do nome mais longo, para as setas não mudarem de lugar. */}
          <span className="inline-grid">
            <span className="col-start-1 row-start-1">
              <span className="inline-block first-letter:uppercase">
                {formatMonthName(`${current}-01`)}
              </span>{" "}
              <span className="text-muted-foreground tabular-nums">
                {current.slice(0, 4)}
              </span>
            </span>
            {monthNames.map((name) => (
              <span
                key={name}
                aria-hidden
                className="invisible col-start-1 row-start-1 max-md:hidden"
              >
                <span className="inline-block first-letter:uppercase">
                  {name}
                </span>{" "}
                <span className="tabular-nums">{current.slice(0, 4)}</span>
              </span>
            ))}
          </span>
        </h1>
        <Button
          variant="icon"
          aria-label="Mês anterior"
          disabled={index === 0}
          focusableWhenDisabled
          onClick={() => goTo(-1)}
        >
          <ChevronLeft aria-hidden className="size-5.5" />
        </Button>
        <Button
          variant="icon"
          aria-label="Próximo mês"
          disabled={index === months.length - 1}
          focusableWhenDisabled
          onClick={() => goTo(1)}
        >
          <ChevronRight aria-hidden className="size-5.5" />
        </Button>
        <div className="flex flex-wrap items-center gap-2.5 max-md:w-full md:ml-auto">
          <div className="max-md:w-full">
            {ownEmployeeId === null ? (
              <ChoiceGroup
                legend="Visão"
                hideLegend
                name="schedule-view"
                value={view}
                options={[
                  { value: "month", label: "Mês" },
                  { value: "special-days", label: "Fins de semana" },
                ]}
                onValueChange={setView}
              />
            ) : (
              <ChoiceGroup
                legend="Mostrar"
                hideLegend
                name="schedule-view"
                value={
                  view === "special-days"
                    ? view
                    : chosenPerson === null
                      ? "team"
                      : "own"
                }
                options={[
                  { value: "team", label: "Equipe" },
                  { value: "own", label: "Só eu" },
                  { value: "special-days", label: "Fins de semana" },
                ]}
                onValueChange={(value) => {
                  setView(value === "special-days" ? value : "month");
                  if (value !== "special-days") {
                    setChosenPerson(value === "own" ? ownEmployeeId : null);
                  }
                }}
              />
            )}
          </div>
          {ownEmployeeId === null && view === "month" && (
            <Select
              aria-label="Mostrar"
              className="min-w-0 max-md:flex-1 md:w-56"
              value={person ?? ""}
              onChange={({ target }) =>
                setChosenPerson(target.value ? Number(target.value) : null)
              }
            >
              <option value="">Equipe toda</option>
              {month?.people.map(({ employeeId, name }) => (
                <option key={employeeId} value={employeeId}>
                  {name}
                </option>
              ))}
            </Select>
          )}
          {isAdmin && view === "month" && month && day && (
            <ChangePeriod
              key={current}
              months={months.map((item) => item.month)}
              people={month.people}
              defaultPerson={person}
              defaultDate={day.date}
              today={today}
            />
          )}
          <ExportLink month={current} className="ml-auto max-md:hidden" />
        </div>
      </div>
      <DraftNotice
        key={current}
        months={months}
        index={index}
        headingRef={headingRef}
        hasUnsavedChanges={edits.months.includes(current)}
      />
      {month && day && view === "special-days" ? (
        <SpecialDays key={current} month={month} today={today} edits={edits} />
      ) : month && day ? (
        <div className="grid items-start gap-5 lg:grid-cols-[306px_minmax(0,1fr)]">
          <Calendar
            month={month}
            person={chosenPerson === ownEmployeeId ? ownEmployeeId : person}
            selected={day.date}
            today={today}
            onSelect={setChosenDate}
          />
          <div className="grid items-start gap-5 md:max-lg:grid-cols-2 lg:order-first">
            <DayDetails month={month} day={day} today={today} />
            <OtherMonths
              months={months}
              index={index}
              person={ownEmployeeId ?? person}
            />
          </div>
        </div>
      ) : errorUpdateCount > 0 ? (
        <LoadError
          isRetrying={isFetching}
          onRetry={() => refetch({ cancelRefetch: false })}
        />
      ) : (
        <Loading />
      )}
      {/* No celular, a barra de cima já fica cheia. */}
      <div className="mt-4 flex justify-center md:hidden">
        <ExportLink month={current} />
      </div>
      {isAdmin && <UnsavedChanges edits={edits} month={current} />}
    </div>
  );
}

/** O arquivo vem da API, com o nome do mês. */
function ExportLink({
  month,
  className,
}: {
  month: string;
  className?: string;
}) {
  return (
    <a
      href={`/api/v1/months/${month}/spreadsheet`}
      download
      className={buttonVariants({ variant: "link", className })}
    >
      Exportar planilha
    </a>
  );
}

type DraftNoticeProps = {
  months: Month[];
  index: number;
  headingRef: RefObject<HTMLElement | null>;
  hasUnsavedChanges: boolean;
};

/** Só admin e RH recebem rascunhos da API; só o admin publica. */
function DraftNotice({
  months,
  index,
  headingRef,
  hasUnsavedChanges,
}: DraftNoticeProps) {
  const [open, setOpen] = useState(false);
  // Sem isto, a janela reapareceria aberta na volta à página.
  useEffect(() => () => setOpen(false), []);
  const openerRef = useRef<HTMLElement | null>(null);
  const { month, status } = months[index];
  const firstDraft = months.find((item) => item.status === "DRAFT")?.month;
  const canPublish = useAccount().role === "ADMIN";

  return (
    <>
      {status === "DRAFT" && (
        <div className="mb-5 flex flex-wrap items-center justify-between gap-x-5 gap-y-3 rounded-3xl bg-warning-soft px-5 py-4 text-warning md:px-6.5">
          <p>
            <strong className="font-semibold">Rascunho.</strong> A equipe só vê{" "}
            {formatMonth(month)} depois da publicação.
          </p>
          {!canPublish ? null : month === firstDraft && hasUnsavedChanges ? (
            <p>Salve ou descarte as mudanças antes de publicar.</p>
          ) : month === firstDraft ? (
            <Button
              className="max-md:w-full"
              onClick={(event) => {
                openerRef.current = event.currentTarget;
                setOpen(true);
              }}
            >
              Publicar
            </Button>
          ) : (
            firstDraft && <p>Publique {formatMonth(firstDraft)} antes.</p>
          )}
        </div>
      )}
      <PublishMonthDialog
        month={month}
        open={open}
        onOpenChange={setOpen}
        openerRef={openerRef}
        fallbackRef={headingRef}
      />
    </>
  );
}
