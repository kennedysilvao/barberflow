"use client";

import Link from "next/link";
import { ArrowRight, Building2, CalendarDays, Check, Scissors, Users } from "lucide-react";
import { PageHeader } from "@/components/app-shell/page-header";
import { Badge } from "@/components/ui/badge";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { can, useMe } from "@/lib/auth";

const steps = [
  { icon: Building2, title: "Complete os dados da barbearia", description: "Endereço, contatos e descrição.", href: "/app/barbearia", done: false },
  { icon: Scissors, title: "Cadastre serviços e barbeiros", description: "Preços, durações e quem atende cada serviço.", soon: true },
  { icon: CalendarDays, title: "Configure os horários", description: "Funcionamento, intervalos e folgas.", soon: true },
  { icon: Users, title: "Convide sua equipe", description: "Gerentes e barbeiros com acesso próprio.", soon: true },
];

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

  return (
    <div className="max-w-4xl">
      <PageHeader title={`Olá, ${firstName}`} description="Vamos deixar sua barbearia pronta para receber agendamentos." />
      <Card>
        <CardHeader>
          <CardTitle>Primeiros passos</CardTitle>
          <CardDescription>Siga a ordem abaixo para publicar sua página de agendamento.</CardDescription>
        </CardHeader>
        <CardContent className="grid gap-2">
          <div className="flex items-center gap-3 rounded-lg border px-4 py-3">
            <span className="flex size-8 items-center justify-center rounded-full bg-gold/15 text-gold">
              <Check className="size-4" aria-hidden />
            </span>
            <div className="flex-1">
              <p className="text-sm font-medium">Conta criada</p>
              <p className="text-sm text-muted-foreground">Sua barbearia já tem um endereço: /b/{me?.tenant?.slug}</p>
            </div>
          </div>
          {steps.map(({ icon: Icon, title, description, href, soon }) => {
            const content = (
              <>
                <span className="flex size-8 items-center justify-center rounded-full bg-muted text-muted-foreground">
                  <Icon className="size-4" aria-hidden />
                </span>
                <div className="flex-1">
                  <p className="text-sm font-medium">{title}</p>
                  <p className="text-sm text-muted-foreground">{description}</p>
                </div>
                {soon ? (
                  <Badge variant="secondary">Em breve</Badge>
                ) : (
                  <ArrowRight className="size-4 text-muted-foreground" aria-hidden />
                )}
              </>
            );
            return href && !soon ? (
              <Link key={title} href={href} className="flex items-center gap-3 rounded-lg border px-4 py-3 transition-colors hover:bg-muted/60">
                {content}
              </Link>
            ) : (
              <div key={title} className="flex items-center gap-3 rounded-lg border px-4 py-3 opacity-70">
                {content}
              </div>
            );
          })}
        </CardContent>
      </Card>
    </div>
  );
}
