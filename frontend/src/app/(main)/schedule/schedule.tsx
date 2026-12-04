"use client";

import { ChevronLeft, ChevronRight } from "lucide-react";
import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useEffect, useRef, useState, type RefObject } from "react";

import { Loading, LoadError } from "@/components/loading";
import { PublishMonthDialog } from "@/components/publish-month-dialog";
import { useAccount } from "@/components/session-gate";
import { Button } from "@/components/ui/button";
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

export function Schedule() {
  const today = useToday();
  const requested = useSearchParams().get("month");
  const isAdmin = useAccount().role === "ADMIN";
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
          {isAdmin ? (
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
          ) : (
            <p>Nenhum mês foi publicado ainda.</p>
          )}
        </Panel>
      </>
    );
  }
  return <MonthView months={months} current={current} today={today} />;
}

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
  // Pessoa escolhida no filtro, ou null para a equipe toda.
  const [chosenPerson, setChosenPerson] = useState<number | null>(null);
  const [chosenDate, setChosenDate] = useState<string | null>(null);
  // O Next mantém a página montada ao sair dela. Quem volta começa pelo dia de hoje.
  useEffect(() => () => setChosenDate(null), []);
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
          <span className="inline-block first-letter:uppercase">
            {formatMonthName(`${current}-01`)}
          </span>{" "}
          <span className="text-muted-foreground">{current.slice(0, 4)}</span>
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
        <div className="flex gap-2.5 max-md:w-full md:ml-auto">
          {ownEmployeeId === null ? (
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
          ) : (
            <ChoiceGroup
              legend="Mostrar"
              hideLegend
              name="schedule-view"
              value={chosenPerson === null ? "team" : "own"}
              options={[
                { value: "team", label: "Equipe" },
                { value: "own", label: "Só eu" },
              ]}
              onValueChange={(value) =>
                setChosenPerson(value === "own" ? ownEmployeeId : null)
              }
            />
          )}
          {isAdmin && month && day && (
            <ChangePeriod
              key={current}
              months={months.map((item) => item.month)}
              people={month.people}
              defaultPerson={person}
              defaultDate={day.date}
            />
          )}
        </div>
      </div>
      <DraftNotice
        key={current}
        months={months}
        index={index}
        headingRef={headingRef}
      />
      {month && day ? (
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
    </div>
  );
}

type DraftNoticeProps = {
  months: Month[];
  index: number;
  headingRef: RefObject<HTMLElement | null>;
};

/** Só o admin recebe rascunhos da API. */
function DraftNotice({ months, index, headingRef }: DraftNoticeProps) {
  const [open, setOpen] = useState(false);
  // Sem isto, a janela reapareceria aberta na volta à página.
  useEffect(() => () => setOpen(false), []);
  const openerRef = useRef<HTMLElement | null>(null);
  const { month, status } = months[index];
  const firstDraft = months.find((item) => item.status === "DRAFT")?.month;

  return (
    <>
      {status === "DRAFT" && (
        <div className="mb-5 flex flex-wrap items-center justify-between gap-x-5 gap-y-3 rounded-3xl bg-warning-soft px-5 py-4 text-warning md:px-6.5">
          <p>
            <strong className="font-semibold">Rascunho.</strong> A equipe só vê{" "}
            {formatMonth(month)} depois da publicação.
          </p>
          {month === firstDraft ? (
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
