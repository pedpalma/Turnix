"use client";

import { Popover } from "@base-ui/react/popover";
import { useQueryClient } from "@tanstack/react-query";
import {
  ArrowLeftRight,
  Bell,
  CalendarCheck,
  CalendarDays,
  type LucideIcon,
} from "lucide-react";
import Link from "next/link";
import { useEffect, useRef, useState } from "react";

import { buttonVariants } from "@/components/ui/button";
import { addDays, dateOf, formatShortDay, timeOf } from "@/lib/dates";
import { refreshMonths } from "@/lib/months";
import {
  type Notification,
  type NotificationType,
  useMarkRead,
  useNotifications,
} from "@/lib/notifications";

const icons: Record<NotificationType, LucideIcon> = {
  SCHEDULE_CHANGED: CalendarDays,
  MONTH_PUBLISHED: CalendarCheck,
  SWAP_REQUESTED: ArrowLeftRight,
  SWAP_ACCEPTED: ArrowLeftRight,
  SWAP_AWAITING_APPROVAL: ArrowLeftRight,
  SWAP_REJECTED: ArrowLeftRight,
  SWAP_APPROVED: ArrowLeftRight,
  SWAP_CANCELLED: ArrowLeftRight,
  SWAP_INVALIDATED: ArrowLeftRight,
};

/** Sininho do topo, com os avisos da conta. Abrir marca como lidos os que estão na lista. */
export function NotificationBell() {
  const { data, refetch } = useNotifications();
  const markRead = useMarkRead();
  const [open, setOpen] = useState(false);
  // Os que estavam por ler ao abrir continuam destacados até fechar.
  const [fresh, setFresh] = useState<ReadonlySet<number>>(new Set());
  // Zero quando não há avisos, para o primeiro também contar como novo.
  useRefreshOnNews(data && (data.notifications[0]?.id ?? 0));
  const unread = data?.unread ?? 0;

  function changeOpen(next: boolean) {
    setOpen(next);
    if (!next || !data) {
      return;
    }
    setFresh(
      new Set(data.notifications.filter((n) => !n.read).map((n) => n.id)),
    );
    if (unread > 0 && data.notifications.length > 0) {
      // Depois de marcar, a lista é buscada de novo.
      markRead.mutate(data.notifications[0].id);
    } else {
      void refetch();
    }
  }

  return (
    <Popover.Root open={open} onOpenChange={changeOpen}>
      <Popover.Trigger
        className={buttonVariants({ variant: "icon", className: "relative" })}
      >
        <Bell aria-hidden className="size-5.5" />
        <span className="sr-only">
          Avisos{unread > 0 && `, ${unread} por ler`}
        </span>
        {unread > 0 && (
          <span
            aria-hidden
            className="absolute -top-0.5 -right-0.5 grid h-5 min-w-5 place-items-center rounded-full bg-danger px-1.5 text-xs font-semibold text-white dark:text-[#181b25]"
          >
            {unread > 9 ? "9+" : unread}
          </span>
        )}
      </Popover.Trigger>
      <Popover.Portal>
        <Popover.Positioner
          sideOffset={8}
          align="end"
          collisionPadding={12}
          className="z-40"
        >
          <Popover.Popup className="flex max-h-[min(540px,var(--available-height))] w-[min(400px,calc(100vw-24px))] origin-(--transform-origin) flex-col rounded-[24px] bg-card shadow-2xl ring-1 ring-border transition duration-150 outline-none data-ending-style:scale-[0.98] data-ending-style:opacity-0 data-starting-style:scale-[0.98] data-starting-style:opacity-0">
            <Popover.Title className="px-5 pt-4.5 pb-2 text-lg">
              Avisos
            </Popover.Title>
            {!data || data.notifications.length === 0 ? (
              <p className="px-5 pb-5 text-muted-foreground">
                {data ? "Nenhum aviso por enquanto." : "Carregando…"}
              </p>
            ) : (
              <ul className="overflow-y-auto px-2 pb-2">
                {data.notifications.map((notification) => (
                  <NotificationItem
                    key={notification.id}
                    notification={notification}
                    isNew={!notification.read || fresh.has(notification.id)}
                    onOpen={() => setOpen(false)}
                  />
                ))}
              </ul>
            )}
          </Popover.Popup>
        </Popover.Positioner>
      </Popover.Portal>
    </Popover.Root>
  );
}

function NotificationItem({
  notification: { type, text, link, createdAt },
  isNew,
  onOpen,
}: {
  notification: Notification;
  isNew: boolean;
  onOpen: () => void;
}) {
  const Icon = icons[type];
  return (
    <li>
      <Link
        href={link}
        onClick={onOpen}
        className="flex gap-3 rounded-2xl p-3 transition-colors hover:bg-muted"
      >
        <span className="grid size-9 shrink-0 place-items-center rounded-full bg-link-soft text-link">
          <Icon aria-hidden className="size-4.5" />
        </span>
        <span className="min-w-0 flex-1">
          <span className={isNew ? "block font-semibold" : "block"}>
            {isNew && <span className="sr-only">Novo: </span>}
            {text}
          </span>
          <time
            dateTime={createdAt}
            className="mt-0.5 block text-sm text-muted-foreground"
          >
            {when(createdAt)}
          </time>
        </span>
        {isNew && (
          <span
            aria-hidden
            className="mt-1.5 size-2.5 shrink-0 rounded-full bg-primary"
          />
        )}
      </Link>
    </li>
  );
}

/** "hoje, 14:30", "ontem, 09:05" ou "12 dez, 10:00", em São Paulo */
function when(instant: string) {
  const date = dateOf(instant);
  const today = dateOf(new Date());
  const day =
    date === today
      ? "hoje"
      : date === addDays(today, -1)
        ? "ontem"
        : formatShortDay(date);
  return `${day}, ${timeOf(instant)}`;
}

/** Um aviso novo quer dizer que a escala ou as trocas mudaram: as telas abertas buscam de novo. */
function useRefreshOnNews(latestId: number | undefined) {
  const client = useQueryClient();
  const previous = useRef(latestId);
  useEffect(() => {
    if (
      latestId !== undefined &&
      previous.current !== undefined &&
      latestId !== previous.current
    ) {
      void refreshMonths(client);
    }
    previous.current = latestId;
  }, [client, latestId]);
}
