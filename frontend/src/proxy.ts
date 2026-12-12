import { NextResponse, type NextRequest } from "next/server";

/**
 * Redirecionamento otimista: sem cookie de sessão, o painel nem é renderizado.
 * NÃO é a verificação de segurança: o backend valida a sessão em toda requisição.
 */
export function proxy(request: NextRequest) {
  if (!request.cookies.has("BF_SESSION")) {
    const url = new URL("/login", request.url);
    url.searchParams.set("next", request.nextUrl.pathname);
    return NextResponse.redirect(url);
  }
  return NextResponse.next();
}

export const config = {
  matcher: ["/app", "/app/:path*"],
};
