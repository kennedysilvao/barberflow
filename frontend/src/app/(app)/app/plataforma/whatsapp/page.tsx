"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { Search, ShieldAlert } from "lucide-react";
import { PageHeader } from "@/components/app-shell/page-header";
import { EmptyState } from "@/components/feedback/empty-state";
import { IntegrationBadge } from "@/components/whatsapp/badges";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Card } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Skeleton } from "@/components/ui/skeleton";
import { useMe } from "@/lib/auth";
import { useDebounced } from "@/lib/use-debounced";
import { useAdminWhatsAppList } from "@/lib/whatsapp";

/** Plataforma: situação do WhatsApp de cada barbearia (somente SUPER_ADMIN). */
export default function PlatformWhatsAppPage() {
  const { data: me } = useMe();
  if (me && !me.superAdmin) {
    return <EmptyState icon={ShieldAlert} title="Acesso restrito" description="Esta área é exclusiva da equipe da plataforma." />;
  }
  return <PlatformWhatsAppList />;
}

function PlatformWhatsAppList() {
  const router = useRouter();
  const [query, setQuery] = useState("");
  const debounced = useDebounced(query, 300);
  const { data, isPending, isError, isPlaceholderData } = useAdminWhatsAppList(debounced);

  return (
    <div className="max-w-5xl">
      <PageHeader title="WhatsApp das barbearias"
        description="Configuração assistida da Cloud API e acompanhamento de falhas de envio (últimos 7 dias)." />
      <div className="relative mb-4 max-w-sm">
        <Search className="pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2 text-muted-foreground" aria-hidden />
        <Input value={query} onChange={(e) => setQuery(e.target.value)} placeholder="Buscar por nome ou endereço"
          aria-label="Buscar barbearia" className="h-10 pl-9" />
      </div>
      {isError && <Alert variant="destructive"><AlertDescription>Não foi possível carregar as barbearias.</AlertDescription></Alert>}
      {isPending && <Skeleton className="h-64 w-full" />}
      {data && (
        <Card className={`overflow-hidden py-0 ${isPlaceholderData ? "opacity-70" : ""}`}>
          <div className="overflow-x-auto">
            <table className="w-full text-sm">
              <thead className="border-b bg-muted/50 text-left text-muted-foreground">
                <tr>
                  <th scope="col" className="px-4 py-3 font-medium">Barbearia</th>
                  <th scope="col" className="px-4 py-3 font-medium">WhatsApp</th>
                  <th scope="col" className="hidden px-4 py-3 font-medium sm:table-cell">Número</th>
                  <th scope="col" className="px-4 py-3 text-right font-medium">Falhas (7 dias)</th>
                </tr>
              </thead>
              <tbody>
                {data.length === 0 && (
                  <tr><td colSpan={4} className="px-4 py-8 text-center text-muted-foreground">Nenhuma barbearia encontrada.</td></tr>
                )}
                {data.map((t) => (
                  <tr key={t.id} className="cursor-pointer border-b last:border-0 hover:bg-muted/40"
                    onClick={() => router.push(`/app/plataforma/whatsapp/${t.id}`)}>
                    <td className="px-4 py-3">
                      <Link href={`/app/plataforma/whatsapp/${t.id}`} onClick={(e) => e.stopPropagation()}
                        className="font-medium underline-offset-4 hover:underline">{t.tradeName}</Link>
                      <p className="text-xs text-muted-foreground">/{t.slug}{!t.active && " · bloqueada"}</p>
                    </td>
                    <td className="px-4 py-3"><IntegrationBadge status={t.whatsappStatus} /></td>
                    <td className="hidden px-4 py-3 tabular-nums sm:table-cell">{t.displayPhoneNumber ?? "—"}</td>
                    <td className={`px-4 py-3 text-right tabular-nums ${t.recentFailures > 0 ? "font-medium text-destructive" : "text-muted-foreground"}`}>
                      {t.recentFailures}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </Card>
      )}
    </div>
  );
}
