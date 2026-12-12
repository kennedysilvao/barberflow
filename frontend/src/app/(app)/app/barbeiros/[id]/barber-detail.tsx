"use client";

import Link from "next/link";
import { ArrowLeft, Mail, Power } from "lucide-react";
import { useState } from "react";
import { toast } from "sonner";
import { BarberAvatar } from "@/components/barbers/barber-avatar";
import { BarberForm } from "@/components/barbers/barber-form";
import { ConfirmDialog } from "@/components/feedback/confirm-dialog";
import { StatusBadge } from "@/components/feedback/status-badge";
import { ImageUpload } from "@/components/media/image-upload";
import { WeekEditor } from "@/components/schedule/week-editor";
import { InviteDialog } from "@/components/team/invite-dialog";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { Skeleton } from "@/components/ui/skeleton";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";
import { ApiError } from "@/lib/api";
import { can, useMe } from "@/lib/auth";
import {
  type Barber,
  useBarber,
  useBarberPhoto,
  useBarbers,
  useBarberSchedule,
  useBarberStatus,
  useSaveBarberSchedule,
  useUpdateBarber,
} from "@/lib/barbers";
import { formatPhone } from "@/lib/format";
import { useTeam } from "@/lib/team";
import { BarberServicesTab } from "./services-tab";
import { TimeOffTab } from "./time-off-tab";

export function BarberDetail({ id }: { id: string }) {
  const { data: me } = useMe();
  const { data: barber, isPending, error } = useBarber(id);
  const canManage = can(me, "BARBERS_MANAGE");

  if (isPending) return <Skeleton className="h-96 w-full max-w-4xl" />;
  if (error || !barber) {
    const notFound = error instanceof ApiError && error.status === 404;
    return (
      <div className="max-w-4xl space-y-4">
        <BackLink />
        <Alert variant="destructive">
          <AlertDescription>{notFound ? "Barbeiro não encontrado." : "Não foi possível carregar o barbeiro."}</AlertDescription>
        </Alert>
      </div>
    );
  }

  return (
    <div className="max-w-4xl space-y-6">
      <BackLink />
      <Header barber={barber} canManage={canManage} canInvite={can(me, "TEAM_MANAGE")} />
      <Tabs defaultValue="perfil">
        <TabsList className="w-full sm:w-fit">
          <TabsTrigger value="perfil">Perfil</TabsTrigger>
          <TabsTrigger value="horarios">Horários</TabsTrigger>
          <TabsTrigger value="folgas">Folgas</TabsTrigger>
          <TabsTrigger value="servicos">Serviços</TabsTrigger>
        </TabsList>
        <TabsContent value="perfil" className="mt-4">
          <ProfileTab barber={barber} canManage={canManage} canSeeTeam={can(me, "TEAM_VIEW")} />
        </TabsContent>
        <TabsContent value="horarios" className="mt-4">
          <ScheduleTab barberId={barber.id} canManage={canManage} />
        </TabsContent>
        <TabsContent value="folgas" className="mt-4">
          <TimeOffTab barberId={barber.id} canManage={canManage} />
        </TabsContent>
        <TabsContent value="servicos" className="mt-4">
          <BarberServicesTab barberId={barber.id} canManage={canManage} />
        </TabsContent>
      </Tabs>
    </div>
  );
}

function BackLink() {
  return (
    <Link href="/app/barbeiros" className="inline-flex items-center gap-1.5 text-sm text-muted-foreground hover:text-foreground">
      <ArrowLeft className="size-4" aria-hidden /> Barbeiros
    </Link>
  );
}

function Header({ barber, canManage, canInvite }: { barber: Barber; canManage: boolean; canInvite: boolean }) {
  const status = useBarberStatus(barber.id);
  const [inviting, setInviting] = useState(false);
  const active = barber.status === "ACTIVE";

  const toggle = async () => {
    try {
      await status.mutateAsync(active ? "INACTIVE" : "ACTIVE");
      toast.success(active ? "Barbeiro desativado." : "Barbeiro reativado.");
    } catch (e) {
      toast.error(e instanceof ApiError ? e.message : "Não foi possível alterar a situação.");
    }
  };

  return (
    <div className="flex flex-col gap-4 sm:flex-row sm:items-center">
      <BarberAvatar name={barber.name} photoUrl={barber.photoUrl} className="size-14 text-base" />
      <div className="flex-1 space-y-1">
        <div className="flex flex-wrap items-center gap-2">
          <h1 className="text-2xl font-semibold tracking-tight">{barber.name}</h1>
          <StatusBadge active={active} />
        </div>
        <p className="text-sm text-muted-foreground">
          {formatPhone(barber.phone)}
          {barber.member ? ` · Acesso ao painel: ${barber.member.email}` : " · Sem acesso ao painel"}
        </p>
      </div>
      <div className="flex flex-wrap gap-2">
        {canInvite && !barber.member && (
          <Button variant="outline" onClick={() => setInviting(true)}><Mail aria-hidden /> Convidar para o painel</Button>
        )}
        {canManage && (active ? (
          <ConfirmDialog
            trigger={<Button variant="outline" disabled={status.isPending}><Power aria-hidden /> Desativar</Button>}
            title="Desativar barbeiro?"
            description="Ele deixa de aparecer para novos agendamentos. Os dados e o histórico são mantidos e você pode reativá-lo depois."
            confirmLabel="Desativar"
            destructive
            onConfirm={toggle}
          />
        ) : (
          <Button variant="outline" disabled={status.isPending} onClick={toggle}><Power aria-hidden /> Reativar</Button>
        ))}
      </div>
      <InviteDialog open={inviting} onOpenChange={setInviting}
        defaults={{ fullName: barber.name, email: barber.email ?? "", role: "BARBER", barberId: barber.id }} />
    </div>
  );
}

function ProfileTab({ barber, canManage, canSeeTeam }: { barber: Barber; canManage: boolean; canSeeTeam: boolean }) {
  const update = useUpdateBarber(barber.id);
  const photo = useBarberPhoto(barber.id);
  const { data: members } = useTeam(canSeeTeam && canManage);
  const { data: barbers } = useBarbers();
  const linked = new Set((barbers ?? []).flatMap((b) => (b.member && b.id !== barber.id ? [b.member.id] : [])));

  return (
    <div className="space-y-4">
      <Card>
        <CardHeader>
          <CardTitle>Foto</CardTitle>
          <CardDescription>Exibida na página pública de agendamento.</CardDescription>
        </CardHeader>
        <CardContent className="pt-2">
          <ImageUpload url={barber.photoUrl} alt={`Foto de ${barber.name}`} shape="circle" disabled={!canManage}
            uploading={photo.upload.isPending} removing={photo.remove.isPending}
            onUpload={(file) => photo.upload.mutateAsync(file)} onRemove={() => photo.remove.mutateAsync()} />
        </CardContent>
      </Card>
      <Card>
        <CardHeader><CardTitle>Dados</CardTitle></CardHeader>
        <CardContent className="pt-2">
          <BarberForm barber={barber} members={canManage ? members : undefined}
            linkedMemberIds={linked} readOnly={!canManage} submitLabel="Salvar alterações"
            onSubmit={async (input) => {
              await update.mutateAsync(input);
              toast.success("Dados do barbeiro salvos.");
            }} />
        </CardContent>
      </Card>
    </div>
  );
}

function ScheduleTab({ barberId, canManage }: { barberId: string; canManage: boolean }) {
  const { data, isPending, isError, dataUpdatedAt } = useBarberSchedule(barberId);
  const save = useSaveBarberSchedule(barberId);

  return (
    <Card>
      <CardHeader>
        <CardTitle>Jornada semanal</CardTitle>
        <CardDescription>
          Dias e horários em que o barbeiro atende, com intervalos como o almoço. Os horários disponíveis
          para agendamento também respeitam o horário de funcionamento da barbearia.
        </CardDescription>
      </CardHeader>
      <CardContent className="pt-2">
        {isError && <Alert variant="destructive"><AlertDescription>Não foi possível carregar a jornada.</AlertDescription></Alert>}
        {isPending ? <Skeleton className="h-80 w-full" /> : data && (
          <WeekEditor key={dataUpdatedAt} value={data} allowBreaks readOnly={!canManage} saving={save.isPending}
            closedLabel="Não atende"
            onSave={async (week) => {
              try {
                await save.mutateAsync(week);
                toast.success("Jornada salva.");
              } catch (e) {
                toast.error(e instanceof ApiError ? e.message : "Não foi possível salvar a jornada.");
                throw e;
              }
            }} />
        )}
      </CardContent>
    </Card>
  );
}
