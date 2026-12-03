import { brand } from "@/brand";
import { Greeting } from "@/components/greeting";

export default function HomePage() {
  return (
    <>
      <Greeting />
      <p className="mt-1.5 text-muted-foreground">{brand.description}</p>
    </>
  );
}
