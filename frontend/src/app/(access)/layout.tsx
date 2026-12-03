import { brand } from "@/brand";
import { LogoSymbol } from "@/brand/logo";
import { MonthToday, TodayLabel } from "@/components/month-today";

export default function AccessLayout({ children }: LayoutProps<"/">) {
  return (
    <main className="mx-auto grid min-h-dvh max-w-310 content-start gap-3.5 p-4 md:grid-cols-[minmax(0,1.15fr)_minmax(0,1fr)] md:content-stretch md:gap-5 md:p-7">
      <div className="relative flex flex-col justify-between gap-10 rounded-[30px] bg-primary px-6 py-6.5 text-primary-foreground md:px-10 md:py-9.5">
        <div className="notch grid h-20 w-24 place-items-center md:h-23 md:w-28">
          <LogoSymbol className="mb-2 ml-2 size-13 md:size-15" />
        </div>
        <div className="pr-24">
          <TodayLabel />
        </div>
        <div className="hidden md:block">
          <MonthToday />
        </div>
        <div>
          <p className="text-[clamp(2.125rem,11vw,2.75rem)] leading-none font-semibold tracking-tight font-stretch-expanded md:text-[clamp(2.75rem,5.6vw,5rem)]">
            {brand.name}
          </p>
          <p className="mt-3">{brand.description}</p>
        </div>
      </div>
      <div className="flex min-h-100 flex-col justify-center rounded-[30px] bg-card px-5.5 py-7 md:p-10">
        {children}
      </div>
    </main>
  );
}
