"use client";

import Link from "next/link";
import { ArrowRight, Building2, CalendarDays, Check, Scissors, Tag, Users } from "lucide-react";
import { PageHeader } from "@/components/app-shell/page-header";
import { Badge } from "@/components/ui/badge";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { can, useMe } from "@/lib/auth";
import { useBarbers } from "@/lib/barbers";
import { useBusinessHours } from "@/lib/schedule";
import { useServices } from "@/lib/services";
import { useTenant } from "@/lib/tenant";
import { useInvitations, useTeam } from "@/lib/team";
import { cn } from "@/lib/utils";

export default function HomePage() {
  const { data: me } = useMe();
  const firstName = me?.user.fullName.split(" ")[0];

  if (me?.superAdmin && !me.tenant) {
    return (
      <PageHeader
        title={`Olá, ${firstName}`}
        description="Você está conectado como administrador da plataforma. O painel administrativo chega na Fase 6."
      />
    );
  }

  if (!can(me, "TENANT_SETTINGS_MANAGE")) {
    return (
      <div className="max-w-4xl">
        <PageHeader title={`Olá, ${firstName}`} description={`Bem-vindo(a) ao painel da ${me?.tenant?.tradeName}.`} />
        <Card>
          <CardHeader>
            <CardTitle>Sua agenda chega em breve</CardTitle>
            <CardDescription>
              Assim que a agenda for liberada, seus atendimentos do dia aparecerão aqui.
            </CardDescription>
          </CardHeader>
        </Card>
      </div>
    );
  }

  return <OwnerHome firstName={firstName} slug={me?.tenant?.slug} />;
}

interface Step {
  icon: typeof Building2;
  title: string;
  description: string;
  href: string;
  done: boolean;
}

/** Primeiros passos com o progresso real da barbearia. */
function OwnerHome({ firstName, slug }: { firstName?: string; slug?: string }) {
  const tenant = useTenant();
  const hours = useBusinessHours();
  const services = useServices();
  const barbers = useBarbers();
  const team = useTeam();
  const invitations = useInvitations();
  const loaded = [tenant, hours, services, barbers, team, invitations].every((q) => q.isSuccess);

  const steps: Step[] = [
    { icon: Building2, title: "Complete os dados da barbearia", description: "Endereço, contatos, logo e descrição.",
      href: "/app/barbearia", done: !!tenant.data?.addressStreet && !!tenant.data?.city },
    { icon: CalendarDays, title: "Defina o horário de funcionamento", description: "Dias e horários em que a barbearia abre.",
      href: "/app/configuracoes", done: (hours.data?.days.length ?? 0) > 0 },
    { icon: Tag, title: "Cadastre os serviços", description: "Preços e durações de cada serviço.",
      href: "/app/servicos", done: (services.data?.length ?? 0) > 0 },
    { icon: Scissors, title: "Cadastre os barbeiros", description: "Jornadas, intervalos, folgas e serviços de cada um.",
      href: "/app/barbeiros", done: (barbers.data?.length ?? 0) > 0 },
    { icon: Users, title: "Convide sua equipe", description: "Gerentes e barbeiros com acesso próprio (opcional).",
      href: "/app/equipe", done: (team.data?.length ?? 0) > 1 || (invitations.data?.length ?? 0) > 0 },
  ];
  const doneCount = steps.filter((s) => s.done).length;

  return (
    <div className="max-w-4xl">
      <PageHeader title={`Olá, ${firstName}`} description="Vamos deixar sua barbearia pronta para receber agendamentos." />
      <Card>
        <CardHeader>
          <CardTitle>Primeiros passos</CardTitle>
          <CardDescription>
            {loaded ? `${doneCount} de ${steps.length} concluídos. ` : ""}
            A página de agendamento online chega na próxima fase.
          </CardDescription>
        </CardHeader>
        <CardContent className="grid gap-2">
          <div className="flex items-center gap-3 rounded-lg border px-4 py-3">
            <span className="flex size-8 items-center justify-center rounded-full bg-gold/15 text-gold">
              <Check className="size-4" aria-hidden />
            </span>
            <div className="flex-1">
              <p className="text-sm font-medium">Conta criada</p>
              <p className="text-sm text-muted-foreground">Sua barbearia já tem um endereço: /b/{slug}</p>
            </div>
          </div>
          {steps.map(({ icon: Icon, title, description, href, done }) => (
            <Link key={title} href={href}
              className="flex items-center gap-3 rounded-lg border px-4 py-3 transition-colors hover:bg-muted/60">
              <span className={cn("flex size-8 items-center justify-center rounded-full",
                done && loaded ? "bg-gold/15 text-gold" : "bg-muted text-muted-foreground")}>
                {done && loaded ? <Check className="size-4" aria-hidden /> : <Icon className="size-4" aria-hidden />}
              </span>
              <div className="flex-1">
                <p className="text-sm font-medium">{title}</p>
                <p className="text-sm text-muted-foreground">{description}</p>
              </div>
              {done && loaded ? (
                <Badge variant="secondary">Concluído</Badge>
              ) : (
                <ArrowRight className="size-4 text-muted-foreground" aria-hidden />
              )}
            </Link>
          ))}
        </CardContent>
      </Card>
    </div>
  );
}
