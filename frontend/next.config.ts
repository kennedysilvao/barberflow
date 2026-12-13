import type { NextConfig } from "next";

/**
 * O navegador fala somente com o Next.js (mesma origem). As chamadas para /api/*
 * são repassadas ao backend pelo Route Handler src/app/api/[...path]/route.ts,
 * então o cookie de sessão (HttpOnly) é sempre first-party e não há CORS.
 */
const isDev = process.env.NODE_ENV !== "production";

/**
 * CSP sem nonce: o app usa Partial Prerendering (cacheComponents), incompatível com
 * nonce por requisição (ver node_modules/next/dist/docs/app/guides/content-security-policy.md).
 * 'unsafe-inline' em scripts é exigido pelos scripts de hidratação do Next.js; o risco
 * de XSS é contido porque o React escapa todo conteúdo e não há HTML vindo do usuário
 * (sem dangerouslySetInnerHTML). Nenhum recurso de terceiros é carregado: fontes são
 * empacotadas no build e imagens vêm da própria origem (/api).
 */
const contentSecurityPolicy = [
  "default-src 'self'",
  `script-src 'self' 'unsafe-inline'${isDev ? " 'unsafe-eval'" : ""}`,
  "style-src 'self' 'unsafe-inline'",
  "img-src 'self' blob: data:",
  "font-src 'self' data:",
  `connect-src 'self'${isDev ? " ws: wss:" : ""}`,
  "object-src 'none'",
  "base-uri 'self'",
  "form-action 'self'",
  "frame-ancestors 'none'",
].join("; ");

const securityHeaders = [
  { key: "Content-Security-Policy", value: contentSecurityPolicy },
  { key: "X-Content-Type-Options", value: "nosniff" },
  { key: "X-Frame-Options", value: "DENY" },
  { key: "Referrer-Policy", value: "strict-origin-when-cross-origin" },
  { key: "Permissions-Policy", value: "camera=(), microphone=(), geolocation=()" },
];

const nextConfig: NextConfig = {
  cacheComponents: true,
  partialPrefetching: true,
  poweredByHeader: false,
  output: "standalone",
  turbopack: {
    rules: {
      "*.css": {
        loaders: ["@tailwindcss/turbopack"],
        as: "*.css",
      },
    },
  },
  async headers() {
    return [{ source: "/:path*", headers: securityHeaders }];
  },
};

export default nextConfig;
