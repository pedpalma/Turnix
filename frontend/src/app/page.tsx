import { brand } from "@/brand";
import { Logo } from "@/brand/logo";
import { ThemeToggle } from "@/components/theme-toggle";

export default function HomePage() {
  return (
    <main className="mx-auto flex max-w-310 items-start justify-between gap-4 px-4 py-6 md:px-7">
      <div>
        <h1>
          <Logo className="h-11" />
        </h1>
        <p className="mt-3 text-muted-foreground">{brand.description}</p>
      </div>
      <ThemeToggle />
    </main>
  );
}
