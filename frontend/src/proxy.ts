import { NextResponse, type NextRequest } from "next/server";

/**
 * Repassa a API quando não há um proxy reverso na frente do site, como no desenvolvimento.
 * Não serve para expor o site direto na internet: o X-Forwarded-For enviado pelo cliente chega
 * à API, que o usa para limitar as tentativas de login. O endereço é lido a cada pedido, para a mesma imagem servir aos dois casos.
 */
export function proxy(request: NextRequest) {
  const apiUrl =
    process.env.API_URL ??
    (process.env.NODE_ENV === "development" ? "http://localhost:8080" : "");
  if (!apiUrl) {
    return NextResponse.next();
  }
  const { pathname, search } = request.nextUrl;
  return NextResponse.rewrite(new URL(pathname + search, apiUrl));
}

export const config = { matcher: "/api/:path*" };
