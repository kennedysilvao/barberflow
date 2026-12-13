"use client";

import { SubscriptionBadge } from "@/components/platform/badges";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { Skeleton } from "@/components/ui/skeleton";
import { formatDate } from "@/lib/format";
import { useCurrentPlan, usageText } from "@/lib/platform";

/** Plano contratado e uso dos limites (proprietário). Mudanças de plano são feitas pelo suporte. */
export function PlanCard() {
  const { data, isPending, isError } = useCurrentPlan();
  if (isError) return null;
  return (
    <Card>
      <CardHeader className="flex flex-row items-start justify-between gap-3">
        <div className="space-y-1.5">
          <CardTitle>Plano {data?.plan?.name ?? ""}</CardTitle>
          <CardDescription>
            {data?.currentPeriodEnd ? `Pago até ${formatDate(data.currentPeriodEnd)}. ` : ""}
            {data?.trialEndsAt ? `Teste até ${formatDate(data.trialEndsAt)}. ` : ""}
            Para mudar de plano, fale com o suporte do BarberFlow.
          </CardDescription>
        </div>
        {data && <SubscriptionBadge status={data.status} />}
      </CardHeader>
      <CardContent>
        {isPending ? <Skeleton className="h-16 w-full" /> : data && (
          <dl className="grid gap-3 text-sm sm:grid-cols-3">
            <div className="rounded-lg border px-3 py-2">
              <dt className="text-xs text-muted-foreground">Barbeiros ativos</dt>
              <dd className="font-medium tabular-nums">{usageText(data.limits.activeBarbers, data.limits.maxBarbers)}</dd>
            </div>
            <div className="rounded-lg border px-3 py-2">
              <dt className="text-xs text-muted-foreground">Acessos da equipe</dt>
              <dd className="font-medium tabular-nums">{usageText(data.limits.staffUsers, data.limits.maxStaffUsers)}</dd>
            </div>
            <div className="rounded-lg border px-3 py-2">
              <dt className="text-xs text-muted-foreground">WhatsApp automático</dt>
              <dd className="font-medium">{data.limits.whatsappEnabled ? "Incluído" : "Não incluído"}</dd>
            </div>
          </dl>
        )}
      </CardContent>
    </Card>
  );
}
