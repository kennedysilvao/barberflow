/** Formatação e conversões de exibição (pt-BR). */

const money = new Intl.NumberFormat("pt-BR", { style: "currency", currency: "BRL" });

export function formatMoney(cents: number): string {
  return money.format(cents / 100);
}

/** "45", "45,5", "45,50", "1.234,56", "R$ 45,00" → centavos. Retorna null se inválido. */
export function parseMoney(value: string): number | null {
  const cleaned = value.replace(/[R$\s]/g, "").replace(/\./g, "").replace(",", ".");
  if (!/^\d+(\.\d{1,2})?$/.test(cleaned)) return null;
  return Math.round(Number(cleaned) * 100);
}

/** Centavos → texto editável ("45,00"). */
export function centsToInput(cents: number): string {
  return (cents / 100).toFixed(2).replace(".", ",");
}

/** "5511988887777" → "(11) 98888-7777". */
export function formatPhone(e164: string | null | undefined): string {
  if (!e164) return "";
  const local = e164.startsWith("55") ? e164.slice(2) : e164;
  const ddd = local.slice(0, 2);
  const number = local.slice(2);
  if (number.length === 9) return `(${ddd}) ${number.slice(0, 5)}-${number.slice(5)}`;
  if (number.length === 8) return `(${ddd}) ${number.slice(0, 4)}-${number.slice(4)}`;
  return e164;
}

export function formatDuration(minutes: number): string {
  const h = Math.floor(minutes / 60);
  const m = minutes % 60;
  if (h === 0) return `${m} min`;
  return m === 0 ? `${h}h` : `${h}h${String(m).padStart(2, "0")}`;
}

/** "09:00:00" → "09:00". */
export function hhmm(time: string): string {
  return time.slice(0, 5);
}

export type Weekday = "MONDAY" | "TUESDAY" | "WEDNESDAY" | "THURSDAY" | "FRIDAY" | "SATURDAY" | "SUNDAY";

export const WEEKDAYS: { key: Weekday; label: string; short: string }[] = [
  { key: "MONDAY", label: "Segunda-feira", short: "Seg" },
  { key: "TUESDAY", label: "Terça-feira", short: "Ter" },
  { key: "WEDNESDAY", label: "Quarta-feira", short: "Qua" },
  { key: "THURSDAY", label: "Quinta-feira", short: "Qui" },
  { key: "FRIDAY", label: "Sexta-feira", short: "Sex" },
  { key: "SATURDAY", label: "Sábado", short: "Sáb" },
  { key: "SUNDAY", label: "Domingo", short: "Dom" },
];

const dateTime = new Intl.DateTimeFormat("pt-BR", { dateStyle: "short", timeStyle: "short" });
const dateOnly = new Intl.DateTimeFormat("pt-BR", { dateStyle: "short" });

/** Data/hora local (sem fuso) vinda da API: "2027-01-10T09:00:00". */
export function formatLocalDateTime(value: string): string {
  return dateTime.format(new Date(value));
}

export function formatLocalDate(value: string): string {
  return dateOnly.format(new Date(value));
}

export function formatInstantDate(value: string): string {
  return dateOnly.format(new Date(value));
}

// ---------------------------------------------------------------- datas "locais" da barbearia
// A API trabalha com datas ("2027-01-10") e horários ("09:00") na hora local da
// barbearia, sem fuso. As funções abaixo tratam essas strings como datas de
// calendário (em UTC internamente), sem conversão de fuso do navegador.

/** Data de hoje no navegador, "yyyy-mm-dd". */
export function todayIso(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
}

function isoToUtc(iso: string): Date {
  const [y, m, d] = iso.split("-").map(Number);
  return new Date(Date.UTC(y!, m! - 1, d!));
}

export function addDaysIso(iso: string, days: number): string {
  const d = isoToUtc(iso);
  d.setUTCDate(d.getUTCDate() + days);
  return d.toISOString().slice(0, 10);
}

/** Dia da semana ISO: 1 = segunda … 7 = domingo. */
export function isoWeekday(iso: string): number {
  const day = isoToUtc(iso).getUTCDay();
  return day === 0 ? 7 : day;
}

const dayChip = new Intl.DateTimeFormat("pt-BR", { weekday: "short", day: "2-digit", month: "short", timeZone: "UTC" });
const longDay = new Intl.DateTimeFormat("pt-BR", { weekday: "long", day: "numeric", month: "long", timeZone: "UTC" });
const weekdayShort = new Intl.DateTimeFormat("pt-BR", { weekday: "short", timeZone: "UTC" });

/** "seg., 14 de dez." */
export function formatDayShort(iso: string): string {
  return dayChip.format(isoToUtc(iso));
}

/** "segunda-feira, 14 de dezembro" */
export function formatDayLong(iso: string): string {
  return longDay.format(isoToUtc(iso));
}

/** "seg" */
export function formatWeekdayShort(iso: string): string {
  return weekdayShort.format(isoToUtc(iso)).replace(".", "");
}

/** Dia do mês ("14"). */
export function dayOfMonth(iso: string): string {
  return String(isoToUtc(iso).getUTCDate());
}

/** "2027-01-10T09:00:00" → "2027-01-10". */
export function datePart(localDateTime: string): string {
  return localDateTime.slice(0, 10);
}

/** "2027-01-10T09:00:00" → "09:00". */
export function timePart(localDateTime: string): string {
  return localDateTime.slice(11, 16);
}

/** "09:30" → minutos desde a meia-noite. */
export function toMinutes(time: string): number {
  const [h, m] = time.split(":").map(Number);
  return h! * 60 + m!;
}

/** Máscara de telefone enquanto digita: "11988887777" → "(11) 98888-7777". */
export function maskPhone(value: string): string {
  const d = value.replace(/\D/g, "").slice(0, 11);
  if (d.length <= 2) return d.length ? `(${d}` : "";
  if (d.length <= 6) return `(${d.slice(0, 2)}) ${d.slice(2)}`;
  if (d.length <= 10) return `(${d.slice(0, 2)}) ${d.slice(2, 6)}-${d.slice(6)}`;
  return `(${d.slice(0, 2)}) ${d.slice(2, 7)}-${d.slice(7)}`;
}

/** Instante (UTC) vindo da API, exibido no fuso do navegador: "10/01/2027 09:00". */
export function formatInstantDateTime(value: string): string {
  return dateTime.format(new Date(value));
}

/** Data de calendário "yyyy-mm-dd" → "dd/mm/aaaa", sem conversão de fuso. */
export function formatDate(iso: string): string {
  const [y, m, d] = iso.split("-");
  return `${d}/${m}/${y}`;
}
