"use client";

import {
  ArrowLeftRight,
  CalendarDays,
  House,
  Users,
  type LucideIcon,
} from "lucide-react";
import Link from "next/link";
import { usePathname } from "next/navigation";

import { useAccount } from "@/components/session-gate";
import { seesEverything } from "@/lib/session";
import { isWaiting, useSwaps } from "@/lib/swaps";

type NavigationItem = {
  href: string;
  label: string;
  icon: LucideIcon;
  /** Só para admin e RH. */
  adminOnly?: boolean;
};

const items: NavigationItem[] = [
  { href: "/", label: "Início", icon: House },
  { href: "/schedule", label: "Escala", icon: CalendarDays },
  { href: "/swaps", label: "Trocas", icon: ArrowLeftRight },
  { href: "/admin", label: "Gerência", icon: Users, adminOnly: true },
];

/** Menu principal: no topo em telas largas, fixo embaixo no celular. */
export function Navigation() {
  const pathname = usePathname();
  const allowed = seesEverything(useAccount().role);
  const visibleItems = items.filter((item) => allowed || !item.adminOnly);
  const waiting = useSwaps("open").data?.swaps.filter(isWaiting).length ?? 0;
  return (
    <nav
      aria-label="Principal"
      className="isolate flex [--pill:var(--navigation)] max-md:fixed max-md:bottom-3.5 max-md:left-1/2 max-md:z-10 max-md:-translate-x-1/2 max-md:drop-shadow-lg md:[--pill:var(--card)]"
    >
      {visibleItems.map(({ href, label, icon: Icon }) => (
        <Link
          key={href}
          href={href}
          aria-current={isCurrent(pathname, href) ? "page" : undefined}
          className="group relative rounded-full bg-(--pill) p-1.25 not-first:pill-joint"
        >
          <span className="flex items-center justify-center font-medium transition-colors max-md:h-13 max-md:w-[min(104px,20vw)] max-md:flex-col max-md:gap-0.5 max-md:rounded-full max-md:text-[0.8125rem] max-md:text-navigation-foreground max-md:group-aria-[current=page]:bg-white max-md:group-aria-[current=page]:text-[#111827] md:rounded-full md:px-5 md:py-2.25 md:text-muted-foreground md:group-hover:text-foreground md:group-aria-[current=page]:bg-foreground md:group-aria-[current=page]:text-background">
            <Icon aria-hidden className="size-5 md:hidden" />
            {label}
            {href === "/swaps" && waiting > 0 && (
              <>
                <span
                  aria-hidden
                  className="grid h-5 min-w-5 place-items-center rounded-full bg-danger px-1.5 text-xs font-semibold text-white max-md:absolute max-md:top-1.5 max-md:right-[calc(50%-34px)] md:ml-2 dark:text-[#181b25]"
                >
                  {waiting}
                </span>
                <span className="sr-only"> ({waiting} esperando você)</span>
              </>
            )}
          </span>
        </Link>
      ))}
    </nav>
  );
}

function isCurrent(pathname: string, href: string) {
  return href === "/"
    ? pathname === "/"
    : pathname === href || pathname.startsWith(`${href}/`);
}
