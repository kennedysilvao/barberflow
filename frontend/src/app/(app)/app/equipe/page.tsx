"use client";

import { useState } from "react";
import { Clock, MailPlus, MoreHorizontal, RefreshCw, Trash2, Users } from "lucide-react";
import { toast } from "sonner";
import { PageHeader } from "@/components/app-shell/page-header";
import { ConfirmDialog } from "@/components/feedback/confirm-dialog";
import { EmptyState } from "@/components/feedback/empty-state";
import { StatusBadge } from "@/components/feedback/status-badge";
import { InviteDialog } from "@/components/team/invite-dialog";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";
import { Skeleton } from "@/components/ui/skeleton";
import { ApiError } from "@/lib/api";
import { can, ROLE_LABEL, useMe } from "@/lib/auth";
import { useBarbers } from "@/lib/barbers";
import { formatInstantDate } from "@/lib/format";
import {
  type Invitation,
  type TeamMember,
  useCancelInvitation,
  useInvitations,
  useResendInvitation,
  useTeam,
  useUpdateMember,
} from "@/lib/team";

function errorMessage(e: unknown, fallback: string) {
  return e instanceof ApiError ? e.message : fallback;
}

export default function TeamPage() {
  const { data: me } = useMe();
  const { data: team, isPending, isError } = useTeam();
  const { data: invitations } = useInvitations();
  const { data: barbers } = useBarbers();
  const [inviting, setInviting] = useState(false);
  const canManage = can(me, "TEAM_MANAGE");
  const barbersWithoutAccess = (barbers ?? []).filter((b) => !b.member && b.status === "ACTIVE");

  const inviteButton = canManage && (
    <Button onClick={() => setInviting(true)}><MailPlus aria-hidden /> Convidar</Button>
  );

  return (
    <div className="max-w-4xl space-y-6">
      <PageHeader title="Equipe" description="Pessoas com acesso ao painel da barbearia e seus perfis." actions={inviteButton} />

      {isError && <Alert variant="destructive"><AlertDescription>Não foi possível carregar a equipe.</AlertDescription></Alert>}
      {isPending && <Skeleton className="h-40 w-full" />}

      {team && team.length === 0 && (
        <EmptyState icon={Users} title="Nenhum membro cadastrado" action={inviteButton} />
      )}

      {team && team.length > 0 && (
        <Card className="overflow-hidden py-0">
          <table className="w-full text-sm">
            <thead className="border-b bg-muted/50 text-left text-muted-foreground">
              <tr>
                <th scope="col" className="px-4 py-3 font-medium">Nome</th>
                <th scope="col" className="hidden px-4 py-3 font-medium sm:table-cell">E-mail</th>
                <th scope="col" className="px-4 py-3 font-medium">Perfil</th>
                <th scope="col" className="px-4 py-3 font-medium">Situação</th>
                {canManage && <th scope="col" className="w-12 px-2 py-3"><span className="sr-only">Ações</span></th>}
              </tr>
            </thead>
            <tbody>
              {team.map((m) => (
                <tr key={m.id} className="border-b last:border-0">
                  <td className="px-4 py-3">
                    <p className="font-medium">{m.fullName}{m.userId === me?.user.id && <span className="font-normal text-muted-foreground"> (você)</span>}</p>
                    <p className="text-xs text-muted-foreground sm:hidden">{m.email}</p>
                  </td>
                  <td className="hidden px-4 py-3 text-muted-foreground sm:table-cell">{m.email}</td>
                  <td className="px-4 py-3">{ROLE_LABEL[m.role]}</td>
                  <td className="px-4 py-3"><StatusBadge active={m.status === "ACTIVE"} /></td>
                  {canManage && (
                    <td className="px-2 py-3">{m.role !== "OWNER" && <MemberActions member={m} />}</td>
                  )}
                </tr>
              ))}
            </tbody>
          </table>
        </Card>
      )}

      {invitations && invitations.length > 0 && (
        <Card>
          <CardHeader>
            <CardTitle>Convites pendentes</CardTitle>
            <CardDescription>A pessoa entra na equipe quando aceita o convite e cria a senha.</CardDescription>
          </CardHeader>
          <CardContent className="pt-2">
            <ul className="divide-y rounded-lg border">
              {invitations.map((i) => <InvitationRow key={i.id} invitation={i} canManage={canManage} />)}
            </ul>
          </CardContent>
        </Card>
      )}

      <InviteDialog open={inviting} onOpenChange={setInviting} barbers={barbersWithoutAccess} />
    </div>
  );
}

function MemberActions({ member }: { member: TeamMember }) {
  const update = useUpdateMember();
  const role = member.role === "OWNER" ? "BARBER" : member.role;
  const active = member.status === "ACTIVE";

  const apply = async (change: Partial<{ role: "MANAGER" | "BARBER"; status: "ACTIVE" | "DISABLED" }>, success: string) => {
    try {
      await update.mutateAsync({ id: member.id, role, status: member.status, ...change });
      toast.success(success);
    } catch (e) {
      toast.error(errorMessage(e, "Não foi possível alterar o membro."));
    }
  };

  return (
    <DropdownMenu>
      <DropdownMenuTrigger asChild>
        <Button variant="ghost" size="icon" aria-label={`Ações para ${member.fullName}`} disabled={update.isPending}>
          <MoreHorizontal aria-hidden />
        </Button>
      </DropdownMenuTrigger>
      <DropdownMenuContent align="end">
        {role === "BARBER" ? (
          <DropdownMenuItem onSelect={() => apply({ role: "MANAGER" }, "Perfil alterado para gerente.")}>Tornar gerente</DropdownMenuItem>
        ) : (
          <DropdownMenuItem onSelect={() => apply({ role: "BARBER" }, "Perfil alterado para barbeiro.")}>Tornar barbeiro</DropdownMenuItem>
        )}
        <DropdownMenuSeparator />
        {active ? (
          <DropdownMenuItem variant="destructive"
            onSelect={() => apply({ status: "DISABLED" }, "Acesso desativado. A sessão da pessoa foi encerrada.")}>
            Desativar acesso
          </DropdownMenuItem>
        ) : (
          <DropdownMenuItem onSelect={() => apply({ status: "ACTIVE" }, "Acesso reativado.")}>Reativar acesso</DropdownMenuItem>
        )}
      </DropdownMenuContent>
    </DropdownMenu>
  );
}

function InvitationRow({ invitation: i, canManage }: { invitation: Invitation; canManage: boolean }) {
  const resend = useResendInvitation();
  const cancel = useCancelInvitation();

  const onResend = async () => {
    try {
      await resend.mutateAsync(i.id);
      toast.success(`Convite reenviado para ${i.email}.`);
    } catch (e) {
      toast.error(errorMessage(e, "Não foi possível reenviar."));
    }
  };

  const onCancel = async () => {
    try {
      await cancel.mutateAsync(i.id);
      toast.success("Convite cancelado.");
    } catch (e) {
      toast.error(errorMessage(e, "Não foi possível cancelar."));
    }
  };

  return (
    <li className="flex flex-col gap-2 px-4 py-3 sm:flex-row sm:items-center">
      <div className="min-w-0 flex-1">
        <p className="truncate text-sm font-medium">{i.fullName} <span className="font-normal text-muted-foreground">· {ROLE_LABEL[i.role]}</span></p>
        <p className="truncate text-sm text-muted-foreground">{i.email}</p>
      </div>
      {i.expired ? (
        <Badge variant="outline" className="w-fit text-destructive">Expirado</Badge>
      ) : (
        <span className="flex items-center gap-1 text-xs text-muted-foreground">
          <Clock className="size-3.5" aria-hidden /> Válido até {formatInstantDate(i.expiresAt)}
        </span>
      )}
      {canManage && (
        <div className="flex gap-1">
          <Button variant="ghost" size="sm" onClick={onResend} disabled={resend.isPending}>
            <RefreshCw aria-hidden /> Reenviar
          </Button>
          <ConfirmDialog
            trigger={<Button variant="ghost" size="icon" aria-label={`Cancelar convite de ${i.email}`} disabled={cancel.isPending}><Trash2 aria-hidden /></Button>}
            title="Cancelar convite?"
            description="O link enviado deixará de funcionar."
            confirmLabel="Cancelar convite"
            destructive
            onConfirm={onCancel}
          />
        </div>
      )}
    </li>
  );
}
