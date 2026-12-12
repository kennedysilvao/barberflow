/**
 * Aceita apenas caminhos internos do painel como destino pós-login, evitando
 * redirecionamento aberto (ex.: ?next=https://site-malicioso).
 */
export function safeNextPath(next: string | null | undefined, fallback = "/app"): string {
  if (!next || !next.startsWith("/app") || next.startsWith("//") || next.includes("\\")) {
    return fallback;
  }
  return next;
}
