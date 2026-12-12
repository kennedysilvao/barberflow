"use client";

import { Users } from "lucide-react";
import { PageHeader } from "@/components/app-shell/page-header";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Badge } from "@/components/ui/badge";
import { Card, CardContent } from "@/components/ui/card";
import { Skeleton } from "@/components/ui/skeleton";
import { ROLE_LABEL } from "@/lib/auth";
import { useTeam } from "@/lib/tenant";

export default function TeamPage() {
  const { data: team, isPending, isError } = useTeam();

  return (
    <div className="max-w-4xl">
      <PageHeader title="Equipe" description="Pessoas com acesso ao painel da barbearia. O cadastro de membros chega na próxima fase." />
      {isError && (
        <Alert variant="destructive"><AlertDescription>Não foi possível carregar a equipe.</AlertDescription></Alert>
      )}
      {isPending && <Skeleton className="h-40 w-full" />}
      {team && team.length === 0 && (
        <Card>
          <CardContent className="flex flex-col items-center gap-2 py-10 text-center">
            <Users className="size-8 text-muted-foreground" aria-hidden />
            <p className="text-sm text-muted-foreground">Nenhum membro cadastrado.</p>
          </CardContent>
        </Card>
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
              </tr>
            </thead>
            <tbody>
              {team.map((m) => (
                <tr key={m.id} className="border-b last:border-0">
                  <td className="px-4 py-3">
                    <p className="font-medium">{m.fullName}</p>
                    <p className="text-xs text-muted-foreground sm:hidden">{m.email}</p>
                  </td>
                  <td className="hidden px-4 py-3 text-muted-foreground sm:table-cell">{m.email}</td>
                  <td className="px-4 py-3">{ROLE_LABEL[m.role]}</td>
                  <td className="px-4 py-3">
                    <Badge variant={m.status === "ACTIVE" ? "secondary" : "outline"}>
                      {m.status === "ACTIVE" ? "Ativo" : "Inativo"}
                    </Badge>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </Card>
      )}
    </div>
  );
}
