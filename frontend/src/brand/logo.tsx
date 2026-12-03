import { brand } from "@/brand";

function SymbolPaths() {
  return (
    <>
      <path
        className="fill-brand-blue"
        d="M43.4 370.6A239 239 0 0 1 420 82L532 194H420L364.1 137.9A160 160 0 0 0 102.6 311.4ZM756.6 429.4A239 239 0 0 1 380 718L238 578H347.8L435.9 662.1A160 160 0 0 0 697.4 488.6ZM240 224H548V305H440V485L360 534V305H240Z"
      />
      <path
        className="fill-brand-violet"
        d="M433 42A239 239 0 0 1 718 420L560 587V488L662.1 364.1A160 160 0 0 0 492.1 101.1ZM367 758A239 239 0 0 1 82 380L240 224V324.5L137.9 435.9A160 160 0 0 0 307.9 698.9ZM478 504H560V587H403ZM576 234L662 319L576 408ZM232 394V572L146 484Z"
      />
    </>
  );
}

/** Só o símbolo, para acompanhar o nome escrito. */
export function LogoSymbol({ className }: { className?: string }) {
  return (
    <svg viewBox="0 0 800 800" aria-hidden className={className}>
      <SymbolPaths />
    </svg>
  );
}

/** Símbolo e nome. O nome usa a cor do texto, para servir aos dois temas. */
export function Logo({ className }: { className?: string }) {
  return (
    <svg
      viewBox="0 0 3100 800"
      role="img"
      aria-label={brand.name}
      className={className}
    >
      <SymbolPaths />
      <path
        fill="currentColor"
        fillRule="evenodd"
        transform="translate(-148.3 -148.3) scale(2.261)"
        d="M500 152H643V186H591V332H552V186H500ZM665 152H704V262A37 37 0 0 0 778 262V152H816.5V261A75.750 75.750 0 0 1 665 261ZM850 152H928A59.5 59.5 0 0 1 949 266L992 332H950L911 270H888V332H850ZM888 185V238H922A26.5 26.5 0 0 0 922 185ZM1018 152H1054L1134 264V152H1172V332H1137L1056.5 219V332H1018ZM1207 152H1245.5V332H1207ZM1270 152H1316L1350 207L1384 152H1428L1373 240L1432 332H1386L1349.5 273L1312 332H1268L1326.5 240Z"
      />
    </svg>
  );
}
