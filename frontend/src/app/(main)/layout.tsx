import { Header } from "@/components/header";
import { SessionGate } from "@/components/session-gate";
import { SpecialDaysEditsProvider } from "@/components/special-days-edits";

export default function MainLayout({ children }: LayoutProps<"/">) {
  return (
    <div className="flex min-h-dvh flex-col">
      <SessionGate allow="active">
        <Header />
        <main className="mx-auto w-full max-w-310 px-4 pt-1.5 pb-28 md:px-7 md:pt-3.5 md:pb-10">
          <SpecialDaysEditsProvider>{children}</SpecialDaysEditsProvider>
        </main>
      </SessionGate>
    </div>
  );
}
