"use client";

import { useSyncExternalStore } from "react";
import { Copy, ExternalLink, Globe } from "lucide-react";
import { toast } from "sonner";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { Input } from "@/components/ui/input";

const noop = () => () => {};

/** Endereço da página pública de agendamento, para copiar e divulgar. */
export function PublicLinkCard({ slug }: { slug: string }) {
  const origin = useSyncExternalStore(noop, () => window.location.origin, () => "");
  const url = `${origin}/b/${slug}`;
  const copy = async () => {
    try {
      await navigator.clipboard.writeText(url);
      toast.success("Link copiado.");
    } catch {
      toast.error("Não foi possível copiar. Selecione o link e copie manualmente.");
    }
  };
  return (
    <Card>
      <CardHeader>
        <CardTitle className="flex items-center gap-2"><Globe className="size-5 text-gold" aria-hidden /> Página de agendamento</CardTitle>
        <CardDescription>Divulgue no Instagram, no Google e no WhatsApp. Seus clientes agendam sem criar conta.</CardDescription>
      </CardHeader>
      <CardContent className="flex flex-col gap-2 sm:flex-row">
        <Input readOnly value={url} aria-label="Endereço da página de agendamento" className="h-10 font-mono text-sm"
          onFocus={(e) => e.target.select()} />
        <div className="flex gap-2">
          <Button type="button" variant="outline" className="h-10" onClick={copy}><Copy aria-hidden /> Copiar</Button>
          <Button type="button" variant="outline" className="h-10" asChild>
            <a href={`/b/${slug}`} target="_blank" rel="noopener noreferrer"><ExternalLink aria-hidden /> Abrir</a>
          </Button>
        </div>
      </CardContent>
    </Card>
  );
}
