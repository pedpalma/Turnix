"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";

import { Logo } from "@/brand/logo";
import { Navigation } from "@/components/navigation";
import { NotificationBell } from "@/components/notification-bell";
import { useAccount } from "@/components/session-gate";
import { ThemeToggle } from "@/components/theme-toggle";
import { displayName } from "@/lib/session";

export function Header() {
  const name = displayName(useAccount());
  const pathname = usePathname();
  return (
    <header className="mx-auto flex h-17.5 w-full max-w-310 items-center justify-between px-4 md:grid md:h-23 md:grid-cols-[1fr_auto_1fr] md:px-7">
      <Link href="/" className="justify-self-start rounded-lg">
        <Logo className="h-9 md:h-11" />
      </Link>
      <Navigation />
      <div className="flex gap-2.5 justify-self-end">
        <ThemeToggle />
        <NotificationBell />
        <Link
          href="/account"
          aria-current={pathname === "/account" ? "page" : undefined}
          className="grid size-11.5 place-items-center rounded-full bg-primary text-[1.0625rem] font-semibold text-primary-foreground transition-colors hover:bg-primary-hover"
        >
          <span aria-hidden>{[...name][0]?.toUpperCase()}</span>
          <span className="sr-only">Sua conta, {name}</span>
        </Link>
      </div>
    </header>
  );
}
