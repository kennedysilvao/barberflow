import type { NextRequest } from "next/server";

/**
 * Proxy de /api/* para o backend Spring.
 *
 * Por que um Route Handler e não `rewrites`: o rewrite externo do Next.js não
 * repassa o IP do cliente (X-Forwarded-For), e o backend usa esse IP no limite de
 * tentativas de login. Sem ele, todos os usuários pareceriam um só IP.
 *
 * Em produção, o proxy reverso/load balancer na frente do Next.js DEVE definir
 * X-Forwarded-For com o IP real (ver docs/deployment.md); este handler o repassa.
 */
const BACKEND_URL = process.env.BACKEND_URL ?? "http://localhost:8080";

/**
 * Backend em outra hospedagem (ex.: Netlify → Render): o segredo prova ao backend que a
 * chamada veio deste proxy, e o IP do cliente segue em header próprio, preenchido com o
 * IP que o Netlify garante (x-nf-client-connection-ip, não falsificável pelo cliente).
 * Sem o segredo (servidor único atrás do Caddy) nada muda. Ver TrustedProxyFilter no backend.
 */
const PROXY_SECRET = process.env.BACKEND_PROXY_SECRET;
const PROXY_SECRET_HEADER = "x-bf-proxy-secret";
const CLIENT_IP_HEADER = "x-bf-client-ip";

const HOP_BY_HOP = ["connection", "keep-alive", "transfer-encoding", "upgrade", "proxy-connection", "te", "trailer", "host", "content-length"];

async function forward(request: NextRequest): Promise<Response> {
  const target = new URL(request.nextUrl.pathname + request.nextUrl.search, BACKEND_URL);

  const headers = new Headers(request.headers);
  HOP_BY_HOP.forEach((h) => headers.delete(h));
  // Nunca repassar estes headers vindos do navegador.
  headers.delete(PROXY_SECRET_HEADER);
  headers.delete(CLIENT_IP_HEADER);
  if (PROXY_SECRET) {
    headers.set(PROXY_SECRET_HEADER, PROXY_SECRET);
    const clientIp = request.headers.get("x-nf-client-connection-ip");
    if (clientIp) headers.set(CLIENT_IP_HEADER, clientIp);
  }
  headers.set("x-forwarded-host", request.headers.get("host") ?? "");
  // Atrás do proxy de borda (HTTPS), o Next.js recebe HTTP: mantém o protocolo informado por ele.
  if (!headers.has("x-forwarded-proto")) {
    headers.set("x-forwarded-proto", request.nextUrl.protocol.replace(":", ""));
  }

  const hasBody = !["GET", "HEAD"].includes(request.method);
  let upstream: Response;
  try {
    upstream = await fetch(target, {
      method: request.method,
      headers,
      body: hasBody ? await request.arrayBuffer() : undefined,
      redirect: "manual",
      cache: "no-store",
    });
  } catch {
    return Response.json(
      { status: 502, code: "BACKEND_UNAVAILABLE", detail: "Serviço temporariamente indisponível. Tente novamente." },
      { status: 502, headers: { "content-type": "application/problem+json" } },
    );
  }

  const responseHeaders = new Headers();
  upstream.headers.forEach((value, key) => {
    if (key === "set-cookie" || key === "content-encoding" || HOP_BY_HOP.includes(key)) return;
    responseHeaders.set(key, value);
  });
  // Vários Set-Cookie (sessão + CSRF) precisam ser repassados separadamente.
  upstream.headers.getSetCookie().forEach((cookie) => responseHeaders.append("set-cookie", cookie));

  return new Response(upstream.body, { status: upstream.status, headers: responseHeaders });
}

export const GET = forward;
export const POST = forward;
export const PUT = forward;
export const PATCH = forward;
export const DELETE = forward;
