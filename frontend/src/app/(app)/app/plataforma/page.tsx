"use client";

import Link from "next/link";
import { ArrowRight } from "lucide-react";
import { PageHeader } from "@/components/app-shell/page-header";
import { AdminOnly } from "@/components/platform/admin-only";
import { SubscriptionBadge, TenantStatusBadge } from "@/components/platform/badges";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { Skeleton } from "@/components/ui/skeleton";
import { formatInstantDateTime } from "@/lib/format";
import { SUBSCRIPTION_LABEL, type SubscriptionStatus, useOverview } from "@/lib/platform";

export default function PlatformOverviewPage() {
  return <AdminOnly><Overview /></AdminOnly>;
}

function Overview() {
  const { data, isPending, isError } = useOverview();
  return (
    <div className="max-w-6xl space-y-6">
      <PageHeader title="Plataforma" description="Visão geral de todas as barbearias."
        actions={<Button asChild><Link href="/app/plataforma/barbearias">Barbearias <ArrowRight aria-hidden /></Link></Button>} />
      {isError && <Alert variant="destructive"><AlertDescription>Não foi possível carregar os indicadores.</AlertDescription></Alert>}
      {isPending && <Skeleton className="h-96 w-full" />}
      {data && (
        <>
          <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
            <Tile label="Barbearias ativas" value={data.tenantsByStatus.ACTIVE ?? 0}
              hint={`${data.tenantsByStatus.BLOCKED ?? 0} bloqueadas · ${data.tenantsLast30Days} novas em 30 dias`} />
            <Tile label="Acessos ativos" value={data.activeUsers} hint={`${data.activeBarbers} barbeiros ativos`} />
            <Tile label="Agendamentos (30 dias)" value={data.appointmentsLast30Days} hint="Criados nos últimos 30 dias" />
            <Tile label="WhatsApp conectado" value={data.whatsappByStatus.CONNECTED ?? 0}
              hint={`${data.whatsappByStatus.ERROR ?? 0} com erro · ${data.whatsappFailuresLast7Days} falhas em 7 dias`}
              alert={(data.whatsappByStatus.ERROR ?? 0) > 0 || data.whatsappFailuresLast7Days > 0} />
          </div>

          <div className="grid gap-6 lg:grid-cols-2">
            <Card>
              <CardHeader>
                <CardTitle>Assinaturas</CardTitle>
                <CardDescription>Controle manual: a cobrança acontece fora do sistema.</CardDescription>
              </CardHeader>
              <CardContent>
                <ul className="divide-y rounded-lg border text-sm">
                  {(Object.keys(SUBSCRIPTION_LABEL) as SubscriptionStatus[]).map((s) => (
                    <li key={s} className="flex items-center justify-between px-3 py-2">
                      <SubscriptionBadge status={s} />
                      <span className="tabular-nums">{data.subscriptionsByStatus[s] ?? 0}</span>
                    </li>
                  ))}
                </ul>
              </CardContent>
            </Card>
            <Card>
              <CardHeader className="flex flex-row items-start justify-between gap-3">
                <div className="space-y-1.5">
                  <CardTitle>Planos</CardTitle>
                  <CardDescription>Barbearias em cada plano.</CardDescription>
                </div>
                <Button variant="outline" size="sm" asChild><Link href="/app/plataforma/planos">Gerenciar</Link></Button>
              </CardHeader>
              <CardContent>
                <ul className="divide-y rounded-lg border text-sm">
                  {data.plans.map((p) => (
                    <li key={p.planId} className="flex items-center justify-between px-3 py-2">
                      <span>{p.name}</span>
                      <span className="tabular-nums">{p.tenants}</span>
                    </li>
                  ))}
                </ul>
              </CardContent>
            </Card>
          </div>

          <Card>
            <CardHeader>
              <CardTitle>Cadastros recentes</CardTitle>
            </CardHeader>
            <CardContent>
              {data.latestTenants.length === 0 ? (
                <p className="text-sm text-muted-foreground">Nenhuma barbearia cadastrada.</p>
              ) : (
                <ul className="divide-y rounded-lg border text-sm">
                  {data.latestTenants.map((t) => (
                    <li key={t.id}>
                      <Link href={`/app/plataforma/barbearias/${t.id}`}
                        className="flex flex-wrap items-center justify-between gap-2 px-3 py-2 hover:bg-muted/50">
                        <span>
                          <span className="font-medium">{t.tradeName}</span>
                          <span className="text-muted-foreground"> · /{t.slug} · {formatInstantDateTime(t.createdAt)}</span>
                        </span>
                        <span className="flex gap-2">
                          <SubscriptionBadge status={t.subscription?.status} />
                          <TenantStatusBadge status={t.status} />
                        </span>
                      </Link>
                    </li>
                  ))}
                </ul>
              )}
            </CardContent>
          </Card>
        </>
      )}
    </div>
  );
}

function Tile({ label, value, hint, alert }: { label: string; value: number; hint: string; alert?: boolean }) {
  return (
    <Card className="gap-2 py-4">
      <CardContent className="space-y-1 px-4">
        <p className="text-sm text-muted-foreground">{label}</p>
        <p className="text-2xl font-semibold tabular-nums">{value}</p>
        <p className={alert ? "text-xs text-destructive" : "text-xs text-muted-foreground"}>{hint}</p>
      </CardContent>
    </Card>
  );
}
