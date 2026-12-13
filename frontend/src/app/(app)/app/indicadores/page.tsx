"use client";

import { useState } from "react";
import { CalendarCheck, CalendarClock, CalendarDays, Download, Info, Loader2 } from "lucide-react";
import { toast } from "sonner";
import { PageHeader } from "@/components/app-shell/page-header";
import { type ChartMetric, DailyChart } from "@/components/dashboard/daily-chart";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuLabel,
  DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Skeleton } from "@/components/ui/skeleton";
import { Tabs, TabsList, TabsTrigger } from "@/components/ui/tabs";
import { ApiError } from "@/lib/api";
import { can, useMe } from "@/lib/auth";
import {
  type Dashboard,
  downloadReport,
  formatLongDate,
  formatShortDate,
  isoDate,
  type PeriodPreset,
  parseIsoDate,
  percent,
  PRESETS,
  presetRange,
  REPORTS,
  type ReportType,
  useDashboard,
} from "@/lib/dashboard";
import { formatMoney } from "@/lib/format";

const MAX_DAYS = 366;

function daysBetween(from: string, to: string): number {
  return Math.round((parseIsoDate(to).getTime() - parseIsoDate(from).getTime()) / 86_400_000);
}

export default function DashboardPage() {
  const { data: me } = useMe();
  const allowed = can(me, "DASHBOARD_VIEW");
  const [preset, setPreset] = useState<PeriodPreset>("month");
  const [custom, setCustom] = useState(() => presetRange("month", isoDate(new Date())));
  const [today, setToday] = useState(() => isoDate(new Date()));

  const range = preset === "custom" ? custom : presetRange(preset, today);
  const customError = preset !== "custom" ? null
    : !custom.from || !custom.to ? "Informe as duas datas."
    : custom.to < custom.from ? "A data final deve ser igual ou posterior à inicial."
    : daysBetween(custom.from, custom.to) >= MAX_DAYS ? "Escolha um período de até 366 dias." : null;

  const query = useDashboard(range.from, range.to, allowed && !customError);
  const data = query.data;
  // O "hoje" que vale é o da barbearia (fuso das configurações), informado pela API.
  if (data && data.snapshot.today !== today) setToday(data.snapshot.today);

  if (me && !allowed) {
    return (
      <div className="max-w-3xl">
        <PageHeader title="Indicadores" />
        <Alert><AlertDescription>Seu perfil não tem acesso aos indicadores da barbearia.</AlertDescription></Alert>
      </div>
    );
  }

  return (
    <div className="max-w-6xl space-y-6">
      <PageHeader
        title="Indicadores"
        description={data ? `De ${formatLongDate(range.from)} a ${formatLongDate(range.to)} · horário da barbearia (${data.timezone}).` : "Desempenho da barbearia no período."}
        actions={<ReportMenu from={range.from} to={range.to} disabled={!!customError} revenue={data?.revenueVisible ?? false} />}
      />

      {/* Filtros: uma linha acima de tudo o que eles afetam. */}
      <div className="flex flex-wrap items-end gap-3">
        <div className="space-y-1.5">
          <Label htmlFor="period">Período</Label>
          <Select value={preset} onValueChange={(v) => {
            if (v === "custom" && preset !== "custom") setCustom(range);
            setPreset(v as PeriodPreset);
          }}>
            <SelectTrigger id="period" className="h-9 w-48"><SelectValue /></SelectTrigger>
            <SelectContent>
              {PRESETS.map((p) => <SelectItem key={p.key} value={p.key}>{p.label}</SelectItem>)}
            </SelectContent>
          </Select>
        </div>
        {preset === "custom" && (
          <>
            <div className="space-y-1.5">
              <Label htmlFor="from">De</Label>
              <Input id="from" type="date" className="h-9 w-40" value={custom.from}
                onChange={(e) => setCustom((c) => ({ ...c, from: e.target.value }))} />
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="to">Até</Label>
              <Input id="to" type="date" className="h-9 w-40" value={custom.to}
                onChange={(e) => setCustom((c) => ({ ...c, to: e.target.value }))} />
            </div>
          </>
        )}
        {query.isFetching && <Loader2 className="mb-2 size-4 animate-spin text-muted-foreground" aria-label="Atualizando" />}
      </div>
      {customError && <p className="text-sm text-destructive" role="alert">{customError}</p>}
      {query.isError && (
        <Alert variant="destructive">
          <AlertDescription>{query.error instanceof ApiError ? query.error.message : "Não foi possível carregar os indicadores."}</AlertDescription>
        </Alert>
      )}

      {!data ? <LoadingState /> : <DashboardBody data={data} />}
    </div>
  );
}

function DashboardBody({ data }: { data: Dashboard }) {
  const { snapshot: s, totals: t } = data;
  const [metric, setMetric] = useState<ChartMetric>("booked");
  const chartMetric: ChartMetric = data.revenueVisible ? metric : "booked";
  const booked = t.total - t.cancelled;
  const finished = t.completed + t.noShow;

  return (
    <>
      <section aria-labelledby="now" className="space-y-3">
        <h2 id="now" className="text-sm font-medium text-muted-foreground">Agora (não depende do período)</h2>
        <div className="grid gap-3 sm:grid-cols-3">
          <StatTile icon={CalendarCheck} label="Agendamentos de hoje" value={s.todayCount}
            hint={formatLongDate(s.today)} />
          <StatTile icon={CalendarDays} label="Agendamentos da semana" value={s.weekCount}
            hint={`${formatShortDate(s.weekStart)} a ${formatShortDate(s.weekEnd)}`} />
          <StatTile icon={CalendarClock} label="Agendamentos futuros" value={s.upcomingCount}
            hint="Pendentes e confirmados a partir de agora" />
        </div>
      </section>

      <section aria-labelledby="period-title" className="space-y-3">
        <h2 id="period-title" className="text-sm font-medium text-muted-foreground">No período</h2>
        <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
          <StatTile label="Agendamentos" value={booked}
            hint={`${t.online} online · ${t.staff} pelo painel · ${t.pending + t.confirmed} em aberto`} />
          <StatTile label="Atendimentos concluídos" value={t.completed}
            hint={finished === 0 ? "Nenhum atendimento finalizado" : `${percent(t.completed, finished)} dos finalizados · ${t.noShow} não compareceram`} />
          <StatTile label="Cancelamentos" value={t.cancelled}
            hint={`${percent(t.cancelled, t.total)} dos agendamentos · ${t.cancelledByCustomer} pelo cliente, ${t.cancelledByStaff} pela barbearia`} />
          {data.revenueVisible && t.revenueCents !== null ? (
            <StatTile label="Faturamento estimado" value={formatMoney(t.revenueCents)}
              hint={`Ticket médio ${formatMoney(t.averageTicketCents ?? 0)}`} />
          ) : (
            <StatTile label="Não compareceram" value={t.noShow}
              hint={finished === 0 ? "Nenhum atendimento finalizado" : `${percent(t.noShow, finished)} dos finalizados`} />
          )}
        </div>
        {data.revenueVisible && (
          <p className="flex items-start gap-2 text-xs text-muted-foreground">
            <Info className="mt-0.5 size-3.5 shrink-0" aria-hidden />
            Faturamento estimado: soma dos atendimentos <strong className="font-medium">concluídos</strong> pelo preço registrado
            no agendamento. Não é fluxo de caixa nem lucro (não considera descontos, gorjetas, formas de pagamento ou despesas).
          </p>
        )}
      </section>

      <Card>
        <CardHeader className="flex flex-row flex-wrap items-start justify-between gap-3">
          <div className="space-y-1.5">
            <CardTitle>{chartMetric === "revenue" ? "Faturamento estimado" : "Agendamentos"} ao longo do período</CardTitle>
            <CardDescription>
              {chartMetric === "revenue" ? "Atendimentos concluídos, pelo preço registrado." : "Agendamentos não cancelados, pela data do atendimento."}
            </CardDescription>
          </div>
          {data.revenueVisible && (
            <Tabs value={metric} onValueChange={(v) => setMetric(v as ChartMetric)}>
              <TabsList>
                <TabsTrigger value="booked">Agendamentos</TabsTrigger>
                <TabsTrigger value="revenue">Faturamento</TabsTrigger>
              </TabsList>
            </Tabs>
          )}
        </CardHeader>
        <CardContent className="pt-6">
          <DailyChart daily={data.daily} metric={chartMetric} />
        </CardContent>
      </Card>

      <div className="grid gap-6 lg:grid-cols-2">
        <ServicesCard data={data} />
        <BarbersCard data={data} />
      </div>
    </>
  );
}

function StatTile({ icon: Icon, label, value, hint }: {
  icon?: typeof CalendarCheck;
  label: string;
  value: number | string;
  hint?: string;
}) {
  return (
    <Card className="gap-2 py-4">
      <CardContent className="space-y-1 px-4">
        <p className="flex items-center gap-1.5 text-sm text-muted-foreground">
          {Icon && <Icon className="size-4" aria-hidden />}{label}
        </p>
        <p className="text-2xl font-semibold tabular-nums tracking-tight">{value}</p>
        {hint && <p className="text-xs text-muted-foreground">{hint}</p>}
      </CardContent>
    </Card>
  );
}

function ServicesCard({ data }: { data: Dashboard }) {
  const max = Math.max(1, ...data.services.map((s) => s.booked));
  return (
    <Card>
      <CardHeader>
        <CardTitle>Serviços mais agendados</CardTitle>
        <CardDescription>Agendamentos não cancelados no período.</CardDescription>
      </CardHeader>
      <CardContent>
        {data.services.length === 0 ? (
          <p className="text-sm text-muted-foreground">Nenhum agendamento no período.</p>
        ) : (
          <table className="w-full text-sm">
            <thead className="text-xs text-muted-foreground">
              <tr className="border-b">
                <th className="py-2 text-left font-medium">Serviço</th>
                <th className="py-2 text-right font-medium">Agend.</th>
                <th className="py-2 text-right font-medium">Concl.</th>
                {data.revenueVisible && <th className="py-2 text-right font-medium">Fat. est.</th>}
              </tr>
            </thead>
            <tbody className="divide-y">
              {data.services.slice(0, 10).map((s) => (
                <tr key={s.serviceId}>
                  <td className="py-2 pr-3">
                    <p className="truncate">{s.name}</p>
                    <div className="mt-1 h-1.5 rounded-full bg-muted" aria-hidden>
                      <div className="h-full rounded-full bg-chart-bar" style={{ width: `${(s.booked / max) * 100}%` }} />
                    </div>
                  </td>
                  <td className="py-2 text-right tabular-nums">{s.booked}</td>
                  <td className="py-2 text-right tabular-nums">{s.completed}</td>
                  {data.revenueVisible && <td className="py-2 text-right tabular-nums">{formatMoney(s.revenueCents ?? 0)}</td>}
                </tr>
              ))}
            </tbody>
          </table>
        )}
        {data.services.length > 10 && (
          <p className="mt-2 text-xs text-muted-foreground">Mostrando 10 de {data.services.length}. O relatório de serviços traz todos.</p>
        )}
      </CardContent>
    </Card>
  );
}

function BarbersCard({ data }: { data: Dashboard }) {
  return (
    <Card>
      <CardHeader>
        <CardTitle>Desempenho dos barbeiros</CardTitle>
        <CardDescription>Comparecimento = concluídos ÷ (concluídos + não compareceu).</CardDescription>
      </CardHeader>
      <CardContent className="overflow-x-auto">
        {data.barbers.length === 0 ? (
          <p className="text-sm text-muted-foreground">Nenhum barbeiro cadastrado.</p>
        ) : (
          <table className="w-full text-sm">
            <thead className="text-xs text-muted-foreground">
              <tr className="border-b">
                <th className="py-2 text-left font-medium">Barbeiro</th>
                <th className="py-2 text-right font-medium">Agend.</th>
                <th className="py-2 text-right font-medium">Concl.</th>
                <th className="py-2 text-right font-medium">Canc.</th>
                <th className="py-2 text-right font-medium" title="Comparecimento">Comp.</th>
                {data.revenueVisible && <th className="py-2 text-right font-medium">Fat. est.</th>}
              </tr>
            </thead>
            <tbody className="divide-y">
              {data.barbers.map((b) => (
                <tr key={b.barberId}>
                  <td className="py-2 pr-3">
                    <span className="truncate">{b.name}</span>
                    {!b.active && <Badge variant="secondary" className="ml-2">Inativo</Badge>}
                  </td>
                  <td className="py-2 text-right tabular-nums">{b.booked}</td>
                  <td className="py-2 text-right tabular-nums">{b.completed}</td>
                  <td className="py-2 text-right tabular-nums">{b.cancelled}</td>
                  <td className="py-2 text-right tabular-nums">{percent(b.completed, b.completed + b.noShow)}</td>
                  {data.revenueVisible && <td className="py-2 text-right tabular-nums">{formatMoney(b.revenueCents ?? 0)}</td>}
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </CardContent>
    </Card>
  );
}

function ReportMenu({ from, to, disabled, revenue }: { from: string; to: string; disabled: boolean; revenue: boolean }) {
  const [busy, setBusy] = useState<ReportType | null>(null);
  const download = async (type: ReportType) => {
    setBusy(type);
    try {
      await downloadReport(type, from, to);
    } catch (e) {
      toast.error(e instanceof ApiError ? e.message : "Não foi possível gerar o relatório.");
    } finally {
      setBusy(null);
    }
  };
  return (
    <DropdownMenu>
      <DropdownMenuTrigger asChild>
        <Button variant="outline" disabled={disabled || busy !== null}>
          {busy ? <Loader2 className="animate-spin" aria-hidden /> : <Download aria-hidden />}
          Relatórios
        </Button>
      </DropdownMenuTrigger>
      <DropdownMenuContent align="end" className="w-72">
        <DropdownMenuLabel className="font-normal text-muted-foreground">
          CSV do período (abre no Excel){revenue ? "" : ", sem valores em reais"}
        </DropdownMenuLabel>
        {REPORTS.map((r) => (
          <DropdownMenuItem key={r.type} onSelect={() => download(r.type)} className="flex-col items-start gap-0.5">
            <span className="font-medium">{r.label}</span>
            <span className="text-xs text-muted-foreground">{r.description}</span>
          </DropdownMenuItem>
        ))}
      </DropdownMenuContent>
    </DropdownMenu>
  );
}

function LoadingState() {
  return (
    <div className="space-y-6" aria-busy="true">
      <div className="grid gap-3 sm:grid-cols-3">
        {[0, 1, 2].map((i) => <Skeleton key={i} className="h-24" />)}
      </div>
      <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
        {[0, 1, 2, 3].map((i) => <Skeleton key={i} className="h-24" />)}
      </div>
      <Skeleton className="h-72" />
    </div>
  );
}
