"use client";

import Link from "next/link";
import { ArrowRight } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { Skeleton } from "@/components/ui/skeleton";
import { useDashboard } from "@/lib/dashboard";
import { todayIso } from "@/lib/format";

/** Resumo da agenda no início do painel (quem tem acesso aos indicadores). */
export function DashboardSummaryCard() {
  const today = todayIso();
  const { data, isPending, isError } = useDashboard(today, today);
  if (isError) return null;
  const items = data ? [
    { label: "Hoje", value: data.snapshot.todayCount },
    { label: "Esta semana", value: data.snapshot.weekCount },
    { label: "Futuros", value: data.snapshot.upcomingCount },
  ] : [];
  return (
    <Card>
      <CardHeader className="flex flex-row items-start justify-between gap-3">
        <div className="space-y-1.5">
          <CardTitle>Resumo</CardTitle>
          <CardDescription>Agendamentos não cancelados.</CardDescription>
        </div>
        <Button variant="outline" size="sm" asChild>
          <Link href="/app/indicadores">Indicadores <ArrowRight aria-hidden /></Link>
        </Button>
      </CardHeader>
      <CardContent>
        {isPending ? <Skeleton className="h-16 w-full" /> : (
          <dl className="grid grid-cols-3 gap-3">
            {items.map((i) => (
              <div key={i.label} className="rounded-lg border px-3 py-2">
                <dt className="text-xs text-muted-foreground">{i.label}</dt>
                <dd className="text-xl font-semibold tabular-nums">{i.value}</dd>
              </div>
            ))}
          </dl>
        )}
      </CardContent>
    </Card>
  );
}
