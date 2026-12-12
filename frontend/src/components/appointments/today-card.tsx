"use client";

import Link from "next/link";
import { ArrowRight } from "lucide-react";
import { StatusPill } from "@/components/appointments/status-pill";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { Skeleton } from "@/components/ui/skeleton";
import { useAppointments } from "@/lib/appointments";
import { timePart, todayIso } from "@/lib/format";

/** Próximos atendimentos de hoje (o barbeiro vê só os próprios). */
export function TodayCard() {
  const today = todayIso();
  const { data, isPending } = useAppointments(today, today, null);
  const active = (data ?? []).filter((a) => a.status === "PENDING" || a.status === "CONFIRMED");
  return (
    <Card>
      <CardHeader className="flex flex-row items-start justify-between gap-3">
        <div className="space-y-1.5">
          <CardTitle>Hoje</CardTitle>
          <CardDescription>
            {isPending ? "Carregando…" : active.length === 0 ? "Nenhum atendimento pendente hoje."
              : `${active.length} atendimento${active.length > 1 ? "s" : ""} a realizar.`}
          </CardDescription>
        </div>
        <Button variant="outline" size="sm" asChild><Link href="/app/agenda">Agenda <ArrowRight aria-hidden /></Link></Button>
      </CardHeader>
      <CardContent>
        {isPending && <Skeleton className="h-24 w-full" />}
        {active.length > 0 && (
          <ul className="divide-y rounded-lg border">
            {active.slice(0, 6).map((a) => (
              <li key={a.id} className="flex items-center gap-3 px-3 py-2 text-sm">
                <span className="w-12 font-semibold tabular-nums">{timePart(a.startsAt)}</span>
                <span className="min-w-0 flex-1 truncate">{a.customer.name} · {a.serviceName}
                  <span className="text-muted-foreground"> · {a.barber.name}</span></span>
                <StatusPill status={a.status} />
              </li>
            ))}
          </ul>
        )}
      </CardContent>
    </Card>
  );
}
