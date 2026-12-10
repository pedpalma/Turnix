import type { ChangeEntry, ChangeItem } from "@/lib/change-log";
import {
  dateOf,
  formatDateTime,
  formatDay,
  formatMonth,
  formatPeriod,
} from "@/lib/dates";
import { joinNames } from "@/lib/schedule";
import { weekdayNames, type Weekday } from "@/lib/schedule-rules";

const statusNames: Record<string, string> = {
  WORK: "trabalho",
  OFF: "folga",
  VACATION: "férias",
  ABSENCE: "ausência",
};

const actionTexts: Record<
  ChangeEntry["action"],
  (entry: ChangeEntry) => string
> = {
  ACCOUNT_CREATED: ({ target }) => `criou a conta de ${target}`,
  ACCOUNT_UPDATED: ({ target }) => `mudou a conta de ${target}`,
  ACCOUNT_DEACTIVATED: ({ target }) => `desativou a conta de ${target}`,
  ACCOUNT_REACTIVATED: ({ target }) => `reativou a conta de ${target}`,
  PASSWORD_RESET: ({ target }) => `criou outra senha provisória para ${target}`,
  EMPLOYEE_JOINED: ({ items }) => `colocou ${peopleOf(items)} na escala`,
  EMPLOYEE_LEFT: ({ items }) => `tirou ${peopleOf(items)} da escala`,
  ROTATION_CHANGED: () => "mudou a ordem do plantão",
  ON_CALL_CHANGED: () => "mudou o plantão",
  HOLIDAY_ADDED: () => "adicionou um feriado",
  HOLIDAY_REMOVED: () => "removeu um feriado",
  MONTH_CREATED: ({ items }) => `criou o rascunho de ${monthOf(items)}`,
  MONTH_PUBLISHED: ({ items }) => `publicou a escala de ${monthOf(items)}`,
  DAY_CHANGED: ({ items }) => `mudou o dia ${formatDay(items[0].firstDate!)}`,
  VACATION_ADDED: ({ items }) => `lançou férias para ${peopleOf(items)}`,
  ABSENCE_ADDED: ({ items }) => `lançou ausência para ${peopleOf(items)}`,
  STANDARD_RESTORED: ({ items }) =>
    `voltou ${peopleOf(items)} ao padrão da escala`,
  SPECIAL_DAYS_CHANGED: () => "mudou fins de semana e feriados",
  SWAP_APPROVED: ({ items }) => `aprovou a troca de ${peopleOf(items)}`,
  FIXED_DAYS_OFF_CHANGED: ({ items }) =>
    items.find(({ field }) => field === "FIXED_DAYS_OFF")?.newValue === "true"
      ? "ligou a folga fixa"
      : "desligou a folga fixa",
  BACKUP_CREATED: () => "baixou um backup",
  BACKUP_RESTORED: () => "restaurou um backup",
};

/** O que foi feito, para vir depois do nome de quem fez. */
export function describeAction(entry: ChangeEntry) {
  return actionTexts[entry.action](entry);
}

function peopleOf(items: ChangeItem[]) {
  return joinNames([...new Set(items.flatMap(({ person }) => person ?? []))]);
}

function monthOf(items: ChangeItem[]) {
  return items
    .map(({ firstDate }) => formatMonth(firstDate!.slice(0, 7)))
    .join();
}

/** Uma linha para cada mudança, com o antes e o depois. Quem teve a mesma mudança nos mesmos dias divide a linha. */
export function describeItems({ action, createdAt, items }: ChangeEntry) {
  const year = dateOf(createdAt).slice(0, 4);
  const groups = new Map<string, ChangeItem[]>();
  for (const item of items) {
    const key = JSON.stringify({ ...item, person: item.person !== null });
    groups.set(key, [...(groups.get(key) ?? []), item]);
  }
  return [...groups.values()].flatMap((group) => {
    const [item] = group;
    const { field, firstDate, lastDate, oldValue, newValue } = item;
    const period =
      firstDate && lastDate ? formatPeriod(firstDate, lastDate, year) : "";
    const people = peopleOf(group);
    switch (field) {
      case "MONTH":
        return [];
      case "BACKUP":
        // Ao baixar, a data do backup é a do próprio registro.
        return action === "BACKUP_RESTORED"
          ? `Backup gerado em ${formatDateTime(newValue!)}`
          : [];
      case "USERNAME":
        // Na restauração, a conta de quem restaurou pode não existir no backup.
        return action === "BACKUP_RESTORED"
          ? `Feito por ${newValue}`
          : `Usuário: ${transition(oldValue, newValue)}`;
      case "NAME":
        return `Nome: ${transition(oldValue, newValue)}`;
      case "FIXED_DAY_OFF":
        return `Folga fixa: ${transition(weekdayOf(oldValue), weekdayOf(newValue) ?? "nenhuma")}`;
      case "FIXED_DAYS_OFF":
        return [];
      case "ROTATION":
        return `Ordem do plantão: ${transition(oldValue, newValue)}`;
      case "HOLIDAY":
        return `${newValue ?? oldValue}, ${period}`;
      case "JOINED":
        return `${people}, ${period}: ${group.length > 1 ? "entraram" : "entrou"} na escala`;
      case "LEFT":
        return `${people}, ${period}: ${group.length > 1 ? "saíram" : "saiu"} da escala`;
      case "STATUS":
        return `${people}, ${period}: ${transition(statusNames[oldValue!], statusNames[newValue!])}`;
      case "NOTE":
        return newValue === null
          ? `Observação removida, ${period}: ${oldValue}`
          : `Observação, ${period}: ${transition(oldValue, newValue)}`;
      case "ON_CALL":
        return `Plantão, ${period}: ${transition(oldValue ?? "ninguém", newValue ?? "ninguém")}`;
    }
  });
}

function weekdayOf(value: string | null) {
  return value === null ? null : weekdayNames[value as Weekday];
}

function transition(oldValue: string | null, newValue: string | null) {
  return oldValue === null ? newValue : `de ${oldValue} para ${newValue}`;
}
