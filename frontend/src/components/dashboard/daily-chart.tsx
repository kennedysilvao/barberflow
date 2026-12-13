"use client";

import { useMemo, useState } from "react";
import { type DayPoint, formatShortDate, parseIsoDate, isoDate } from "@/lib/dashboard";
import { formatMoney } from "@/lib/format";
import { cn } from "@/lib/utils";

export type ChartMetric = "booked" | "revenue";

interface Bucket {
  key: string;
  label: string;
  detail: string;
  booked: number;
  completed: number;
  cancelled: number;
  revenueCents: number;
}

const monthLabel = new Intl.DateTimeFormat("pt-BR", { month: "short", year: "2-digit" });

/** Agrupa por dia (até 62 dias), semana (até 26 semanas) ou mês, para manter as barras legíveis. */
function bucketize(daily: DayPoint[]): { buckets: Bucket[]; unit: string } {
  const unit = daily.length <= 62 ? "dia" : daily.length <= 182 ? "semana" : "mês";
  const map = new Map<string, Bucket>();
  for (const d of daily) {
    const date = parseIsoDate(d.date);
    let key = d.date;
    let label = formatShortDate(d.date);
    let detail = new Intl.DateTimeFormat("pt-BR", { weekday: "long", day: "2-digit", month: "2-digit" }).format(date);
    if (unit === "semana") {
      const monday = new Date(date);
      monday.setDate(date.getDate() - ((date.getDay() + 6) % 7));
      key = isoDate(monday);
      label = formatShortDate(key);
      detail = `Semana de ${formatShortDate(key)}`;
    } else if (unit === "mês") {
      key = d.date.slice(0, 7);
      label = monthLabel.format(date);
      detail = new Intl.DateTimeFormat("pt-BR", { month: "long", year: "numeric" }).format(date);
    }
    const b = map.get(key) ?? { key, label, detail, booked: 0, completed: 0, cancelled: 0, revenueCents: 0 };
    b.booked += d.total - d.cancelled;
    b.completed += d.completed;
    b.cancelled += d.cancelled;
    b.revenueCents += d.revenueCents ?? 0;
    map.set(key, b);
  }
  return { buckets: [...map.values()], unit };
}

/** "Bom" teto para o eixo: 1, 2, 2,5 ou 5 × 10^n acima do máximo. */
function niceMax(value: number): number {
  if (value <= 0) return 1;
  const exp = Math.pow(10, Math.floor(Math.log10(value)));
  for (const step of [1, 2, 2.5, 5, 10]) {
    if (step * exp >= value) return step * exp;
  }
  return 10 * exp;
}

/**
 * Barras verticais de uma única série (agendamentos não cancelados ou faturamento estimado).
 * Série única: sem legenda; o título do cartão nomeia a medida. Passar o mouse (ou focar
 * com o teclado) mostra os números do dia. A mesma informação está na tabela abaixo do gráfico.
 */
export function DailyChart({ daily, metric }: { daily: DayPoint[]; metric: ChartMetric }) {
  const { buckets, unit } = useMemo(() => bucketize(daily), [daily]);
  const [active, setActive] = useState<number | null>(null);
  const value = (b: Bucket) => (metric === "revenue" ? b.revenueCents : b.booked);
  const max = niceMax(Math.max(0, ...buckets.map(value)));
  const fmt = (v: number) => (metric === "revenue" ? formatMoney(v) : String(v));
  const labelEvery = Math.max(1, Math.ceil(buckets.length / 8));
  const hovered = active === null ? null : buckets[active];
  const empty = buckets.every((b) => value(b) === 0);
  const frac = active === null ? 0.5 : (active + 0.5) / buckets.length;

  return (
    <div>
      <div className="relative">
        {/* Eixo e grade: discretos. */}
        <div className="pointer-events-none absolute inset-x-0 top-0 flex h-48 flex-col justify-between text-[11px] text-muted-foreground">
          {[max, max / 2, 0].map((v) => (
            <div key={v} className="flex items-center gap-2">
              <span className="w-16 shrink-0 text-right tabular-nums">{fmt(v)}</span>
              <span className="h-px flex-1 bg-border/70" />
            </div>
          ))}
        </div>
        <div className="ml-[4.5rem] flex h-48 items-end gap-0.5" onMouseLeave={() => setActive(null)}>
          {buckets.map((b, i) => {
            const v = value(b);
            const height = v === 0 ? 0 : Math.max(2, (v / max) * 100);
            return (
              <button
                key={b.key}
                type="button"
                className="group relative flex h-full min-w-0 flex-1 items-end justify-center outline-none"
                onMouseEnter={() => setActive(i)}
                onFocus={() => setActive(i)}
                onBlur={() => setActive(null)}
                aria-label={`${b.detail}: ${b.booked} agendamentos, ${b.completed} concluídos, ${b.cancelled} cancelados${metric === "revenue" ? `, ${formatMoney(b.revenueCents)}` : ""}`}
              >
                <span
                  className={cn(
                    "block w-full max-w-10 rounded-t-[4px] bg-chart-bar transition-opacity",
                    active !== null && active !== i && "opacity-50",
                    "group-focus-visible:ring-2 group-focus-visible:ring-ring",
                  )}
                  style={{ height: `${height}%` }}
                />
              </button>
            );
          })}
        </div>
        {hovered && (
          <div
            role="status"
            className={cn("pointer-events-none absolute -top-2 z-10 w-52 -translate-y-full rounded-lg border bg-popover p-3 text-xs shadow-md",
              frac < 0.2 ? "translate-x-0" : frac > 0.8 ? "-translate-x-full" : "-translate-x-1/2")}
            style={{ left: `calc(4.5rem + (100% - 4.5rem) * ${frac})` }}
          >
            <p className="mb-1 font-medium capitalize text-popover-foreground">{hovered.detail}</p>
            <dl className="grid grid-cols-[1fr_auto] gap-x-3 gap-y-0.5 text-muted-foreground">
              <dt>Agendamentos</dt><dd className="text-right tabular-nums text-foreground">{hovered.booked}</dd>
              <dt>Concluídos</dt><dd className="text-right tabular-nums text-foreground">{hovered.completed}</dd>
              <dt>Cancelados</dt><dd className="text-right tabular-nums text-foreground">{hovered.cancelled}</dd>
              {metric === "revenue" && (
                <>
                  <dt>Faturamento est.</dt>
                  <dd className="text-right tabular-nums text-foreground">{formatMoney(hovered.revenueCents)}</dd>
                </>
              )}
            </dl>
          </div>
        )}
      </div>
      <div className="ml-[4.5rem] mt-1 flex gap-0.5 text-[11px] text-muted-foreground">
        {buckets.map((b, i) => (
          <span key={b.key} className="min-w-0 flex-1 truncate text-center">
            {i % labelEvery === 0 ? b.label : ""}
          </span>
        ))}
      </div>
      {empty && <p className="mt-2 text-center text-sm text-muted-foreground">Nenhum dado no período.</p>}
      <details className="mt-4 text-sm">
        <summary className="cursor-pointer text-muted-foreground hover:text-foreground">Ver dados em tabela (por {unit})</summary>
        <div className="mt-2 max-h-72 overflow-auto rounded-lg border">
          <table className="w-full text-left text-sm">
            <thead className="sticky top-0 bg-muted text-xs text-muted-foreground">
              <tr>
                <th className="px-3 py-2 font-medium">Período</th>
                <th className="px-3 py-2 text-right font-medium">Agendamentos</th>
                <th className="px-3 py-2 text-right font-medium">Concluídos</th>
                <th className="px-3 py-2 text-right font-medium">Cancelados</th>
                {metric === "revenue" && <th className="px-3 py-2 text-right font-medium">Faturamento est.</th>}
              </tr>
            </thead>
            <tbody className="divide-y">
              {buckets.map((b) => (
                <tr key={b.key}>
                  <td className="px-3 py-1.5 capitalize">{b.detail}</td>
                  <td className="px-3 py-1.5 text-right tabular-nums">{b.booked}</td>
                  <td className="px-3 py-1.5 text-right tabular-nums">{b.completed}</td>
                  <td className="px-3 py-1.5 text-right tabular-nums">{b.cancelled}</td>
                  {metric === "revenue" && <td className="px-3 py-1.5 text-right tabular-nums">{formatMoney(b.revenueCents)}</td>}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </details>
    </div>
  );
}
