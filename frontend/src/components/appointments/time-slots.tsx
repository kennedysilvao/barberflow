"use client";

import { cn } from "@/lib/utils";
import { hhmm, toMinutes } from "@/lib/format";

const PERIODS = [
  { label: "Manhã", from: 0, to: 12 * 60 },
  { label: "Tarde", from: 12 * 60, to: 18 * 60 },
  { label: "Noite", from: 18 * 60, to: 24 * 60 },
];

/** Horários livres agrupados por período, como botões de seleção única. */
export function TimeSlots({ times, value, onChange, size = "default" }: {
  times: string[];
  value: string | null;
  onChange: (time: string) => void;
  size?: "default" | "large";
}) {
  return (
    <div className="space-y-3" role="radiogroup" aria-label="Horários disponíveis">
      {PERIODS.map((p) => {
        const list = times.map(hhmm).filter((t) => toMinutes(t) >= p.from && toMinutes(t) < p.to);
        if (list.length === 0) return null;
        return (
          <div key={p.label} className="space-y-1.5">
            <p className="text-xs font-medium text-muted-foreground uppercase">{p.label}</p>
            <div className={cn("grid gap-2", size === "large" ? "grid-cols-3 sm:grid-cols-4" : "grid-cols-4 sm:grid-cols-6")}>
              {list.map((t) => (
                <button key={t} type="button" role="radio" aria-checked={value === t} onClick={() => onChange(t)}
                  className={cn(
                    "rounded-md border text-sm tabular-nums transition-colors focus-visible:ring-2 focus-visible:ring-ring focus-visible:outline-none",
                    size === "large" ? "h-11" : "h-9",
                    value === t ? "border-primary bg-primary text-primary-foreground" : "hover:bg-muted",
                  )}>
                  {t}
                </button>
              ))}
            </div>
          </div>
        );
      })}
    </div>
  );
}
