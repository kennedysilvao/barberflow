"use client";

import { useState } from "react";
import { Copy, Loader2, Plus, X } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Switch } from "@/components/ui/switch";
import { Tooltip, TooltipContent, TooltipTrigger } from "@/components/ui/tooltip";
import { hhmm, type Weekday, WEEKDAYS } from "@/lib/format";
import type { DayDto, TimeRangeDto, Week } from "@/lib/schedule";
import { cn } from "@/lib/utils";

interface DayState {
  open: boolean;
  start: string;
  end: string;
  breaks: TimeRangeDto[];
}

type State = Record<Weekday, DayState>;

const DEFAULT_DAY: DayState = { open: false, start: "09:00", end: "18:00", breaks: [] };

function toState(week: Week | undefined): State {
  const state = Object.fromEntries(WEEKDAYS.map((d) => [d.key, { ...DEFAULT_DAY }])) as State;
  week?.days.forEach((d) => {
    state[d.weekday] = {
      open: true,
      start: hhmm(d.start),
      end: hhmm(d.end),
      breaks: d.breaks.map((b) => ({ start: hhmm(b.start), end: hhmm(b.end) })),
    };
  });
  return state;
}

function toWeek(state: State): Week {
  const days: DayDto[] = WEEKDAYS.filter((d) => state[d.key].open).map((d) => ({
    weekday: d.key,
    start: state[d.key].start,
    end: state[d.key].end,
    breaks: state[d.key].breaks,
  }));
  return { days };
}

const minutes = (t: string) => Number(t.slice(0, 2)) * 60 + Number(t.slice(3, 5));

/** Mesmas regras do backend (WeeklySchedules), para feedback imediato. */
function validateDay(day: DayState): string | null {
  if (!day.open) return null;
  if (!day.start || !day.end) return "Informe início e término.";
  const all = [{ start: day.start, end: day.end }, ...day.breaks];
  if (all.some((r) => !r.start || !r.end)) return "Preencha todos os horários.";
  if (all.some((r) => minutes(r.start) % 5 !== 0 || minutes(r.end) % 5 !== 0)) return "Use horários em múltiplos de 5 minutos.";
  if (minutes(day.start) >= minutes(day.end)) return "O término deve ser depois do início.";
  const sorted = [...day.breaks].sort((a, b) => minutes(a.start) - minutes(b.start));
  for (let i = 0; i < sorted.length; i++) {
    const b = sorted[i]!;
    if (minutes(b.start) >= minutes(b.end)) return "No intervalo, o término deve ser depois do início.";
    if (minutes(b.start) < minutes(day.start) || minutes(b.end) > minutes(day.end)) {
      return "Os intervalos devem ficar dentro do horário.";
    }
    if (i > 0 && minutes(sorted[i - 1]!.end) > minutes(b.start)) return "Os intervalos não podem se sobrepor.";
  }
  return null;
}

/**
 * Editor de grade semanal: um horário por dia e, opcionalmente, intervalos.
 * Salva a semana inteira de uma vez (dias desligados = fechado / não atende).
 */
export function WeekEditor({ value, allowBreaks, readOnly, saving, onSave, closedLabel = "Fechado" }: {
  value: Week | undefined;
  allowBreaks: boolean;
  readOnly?: boolean;
  saving?: boolean;
  onSave: (week: Week) => Promise<unknown>;
  closedLabel?: string;
}) {
  const [state, setState] = useState<State>(() => toState(value));
  const [dirty, setDirty] = useState(false);
  const errors = Object.fromEntries(WEEKDAYS.map((d) => [d.key, validateDay(state[d.key])])) as Record<Weekday, string | null>;
  const hasErrors = Object.values(errors).some(Boolean);

  const update = (key: Weekday, patch: Partial<DayState>) => {
    setState((s) => ({ ...s, [key]: { ...s[key], ...patch } }));
    setDirty(true);
  };

  const copyToOpenDays = (key: Weekday) => {
    setState((s) => {
      const source = s[key];
      const next = { ...s };
      WEEKDAYS.forEach((d) => {
        if (d.key !== key && s[d.key].open) {
          next[d.key] = { open: true, start: source.start, end: source.end, breaks: source.breaks.map((b) => ({ ...b })) };
        }
      });
      return next;
    });
    setDirty(true);
  };

  const save = async () => {
    try {
      await onSave(toWeek(state));
      setDirty(false);
    } catch {
      // o erro já foi exibido por quem chamou; mantém as alterações para correção
    }
  };

  return (
    <div className="space-y-4">
      <ul className="divide-y rounded-lg border">
        {WEEKDAYS.map(({ key, label }) => {
          const day = state[key];
          const error = errors[key];
          return (
            <li key={key} className="flex flex-col gap-3 p-3 sm:flex-row sm:items-start sm:gap-4">
              <label className="flex w-44 shrink-0 items-center gap-3 pt-1.5 text-sm font-medium">
                <Switch checked={day.open} disabled={readOnly} aria-label={`${label}: aberto`}
                  onCheckedChange={(open) => update(key, { open })} />
                {label}
              </label>
              {day.open ? (
                <div className="flex flex-1 flex-col gap-2">
                  <div className="flex flex-wrap items-center gap-2">
                    <TimeInput value={day.start} disabled={readOnly} label={`${label}: início`}
                      onChange={(start) => update(key, { start })} />
                    <span className="text-sm text-muted-foreground">às</span>
                    <TimeInput value={day.end} disabled={readOnly} label={`${label}: término`}
                      onChange={(end) => update(key, { end })} />
                    {!readOnly && (
                      <Tooltip>
                        <TooltipTrigger asChild>
                          <Button type="button" variant="ghost" size="icon" className="size-8"
                            aria-label={`Copiar o horário de ${label} para os outros dias abertos`}
                            onClick={() => copyToOpenDays(key)}>
                            <Copy aria-hidden />
                          </Button>
                        </TooltipTrigger>
                        <TooltipContent>Copiar para os outros dias abertos</TooltipContent>
                      </Tooltip>
                    )}
                  </div>
                  {allowBreaks && (
                    <div className="flex flex-col gap-2">
                      {day.breaks.map((b, i) => (
                        <div key={i} className="flex flex-wrap items-center gap-2 text-sm">
                          <span className="w-16 text-muted-foreground">Intervalo</span>
                          <TimeInput value={b.start} disabled={readOnly} label={`${label}: início do intervalo ${i + 1}`}
                            onChange={(start) => update(key, { breaks: day.breaks.map((x, j) => (j === i ? { ...x, start } : x)) })} />
                          <span className="text-muted-foreground">às</span>
                          <TimeInput value={b.end} disabled={readOnly} label={`${label}: fim do intervalo ${i + 1}`}
                            onChange={(end) => update(key, { breaks: day.breaks.map((x, j) => (j === i ? { ...x, end } : x)) })} />
                          {!readOnly && (
                            <Button type="button" variant="ghost" size="icon" className="size-8"
                              aria-label={`Remover intervalo ${i + 1} de ${label}`}
                              onClick={() => update(key, { breaks: day.breaks.filter((_, j) => j !== i) })}>
                              <X aria-hidden />
                            </Button>
                          )}
                        </div>
                      ))}
                      {!readOnly && day.breaks.length < 4 && (
                        <Button type="button" variant="link" size="sm" className="h-auto w-fit p-0"
                          onClick={() => update(key, { breaks: [...day.breaks, { start: "12:00", end: "13:00" }] })}>
                          <Plus aria-hidden /> Adicionar intervalo
                        </Button>
                      )}
                    </div>
                  )}
                  {error && <p role="alert" className="text-sm text-destructive">{error}</p>}
                </div>
              ) : (
                <p className="pt-1.5 text-sm text-muted-foreground">{closedLabel}</p>
              )}
            </li>
          );
        })}
      </ul>
      {!readOnly && (
        <div className="flex justify-end">
          <Button type="button" onClick={save} disabled={!dirty || hasErrors || saving}>
            {saving && <Loader2 className="animate-spin" aria-hidden />}
            Salvar horários
          </Button>
        </div>
      )}
    </div>
  );
}

function TimeInput({ value, onChange, label, disabled }: {
  value: string;
  onChange: (value: string) => void;
  label: string;
  disabled?: boolean;
}) {
  return (
    <Input type="time" step={300} value={value} disabled={disabled} aria-label={label}
      className={cn("h-9 w-[7.5rem]")} onChange={(e) => onChange(e.target.value)} />
  );
}
