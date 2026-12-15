/**
 * Cliente HTTP do BarblyDigital.
 *
 * - A sessão vive em um cookie HttpOnly (BF_SESSION) que o JavaScript não lê.
 * - Requisições que alteram estado enviam o token CSRF (cookie XSRF-TOKEN →
 *   header X-XSRF-TOKEN). Se o token expirar, ele é renovado e a chamada repetida uma vez.
 * - Erros chegam no formato Problem Details e viram ApiError.
 */

export class ApiError extends Error {
  constructor(
    public readonly status: number,
    public readonly code: string,
    message: string,
    public readonly fieldErrors: Record<string, string> = {},
  ) {
    super(message);
    this.name = "ApiError";
  }
}

type Method = "GET" | "POST" | "PUT" | "PATCH" | "DELETE";

interface RequestOptions {
  method?: Method;
  /** Objeto serializado como JSON, ou FormData (upload de arquivo). */
  body?: unknown;
  signal?: AbortSignal;
}

const CSRF_COOKIE = "XSRF-TOKEN";
const CSRF_HEADER = "X-XSRF-TOKEN";

function readCookie(name: string): string | null {
  if (typeof document === "undefined") return null;
  const match = document.cookie.split("; ").find((c) => c.startsWith(`${name}=`));
  return match ? decodeURIComponent(match.slice(name.length + 1)) : null;
}

async function refreshCsrfToken(): Promise<void> {
  await fetch("/api/auth/csrf", { credentials: "same-origin", cache: "no-store" });
}

async function toApiError(res: Response): Promise<ApiError> {
  let body: { code?: string; detail?: string; errors?: Record<string, string> } | null = null;
  try {
    body = await res.json();
  } catch {
    // corpo vazio ou não-JSON
  }
  const fallback =
    res.status >= 500
      ? "Não foi possível concluir a operação. Tente novamente em instantes."
      : "Não foi possível concluir a operação.";
  return new ApiError(res.status, body?.code ?? `HTTP_${res.status}`, body?.detail ?? fallback, body?.errors ?? {});
}

export async function api<T = void>(path: string, options: RequestOptions = {}): Promise<T> {
  const method = options.method ?? "GET";
  const mutating = method !== "GET";

  if (mutating && !readCookie(CSRF_COOKIE)) {
    await refreshCsrfToken();
  }

  const isForm = typeof FormData !== "undefined" && options.body instanceof FormData;

  const send = () => {
    const headers: Record<string, string> = { Accept: "application/json" };
    // Para FormData o navegador define o Content-Type com o boundary.
    if (options.body !== undefined && !isForm) headers["Content-Type"] = "application/json";
    if (mutating) headers[CSRF_HEADER] = readCookie(CSRF_COOKIE) ?? "";
    return fetch(`/api${path}`, {
      method,
      headers,
      body: options.body === undefined ? undefined : isForm ? (options.body as FormData) : JSON.stringify(options.body),
      credentials: "same-origin",
      cache: "no-store",
      signal: options.signal,
    });
  };

  let res: Response;
  try {
    res = await send();
    if (res.status === 403 && mutating) {
      const error = await toApiError(res.clone());
      if (error.code === "CSRF_INVALID") {
        await refreshCsrfToken();
        res = await send();
      }
    }
  } catch (e) {
    if (e instanceof DOMException && e.name === "AbortError") throw e;
    throw new ApiError(0, "NETWORK_ERROR", "Sem conexão com o servidor. Verifique sua internet.");
  }

  if (!res.ok) throw await toApiError(res);
  if (res.status === 204 || res.status === 202) return undefined as T;
  const text = await res.text();
  return (text ? JSON.parse(text) : undefined) as T;
}

/** Envia um arquivo (campo "file") como multipart/form-data. */
export function apiUpload<T>(path: string, file: File, method: Method = "PUT"): Promise<T> {
  const form = new FormData();
  form.append("file", file);
  return api<T>(path, { method, body: form });
}
