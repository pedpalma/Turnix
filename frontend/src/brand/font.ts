import localFont from "next/font/local";

/** Fonte do sistema, exposta na variável --font-brand. */
export const brandFont = localFont({
  src: "./fonts/archivo.woff2",
  variable: "--font-brand",
  weight: "400 700",
  declarations: [{ prop: "font-stretch", value: "100% 125%" }],
});
