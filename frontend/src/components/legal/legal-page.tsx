import { TriangleAlert } from "lucide-react";

/**
 * Moldura dos textos legais. Os textos são MODELOS: precisam ser revisados por
 * assessoria jurídica e ter os campos entre colchetes preenchidos antes do lançamento.
 */
export function LegalPage({ title, updated, children }: { title: string; updated: string; children: React.ReactNode }) {
  return (
    <article className="space-y-6 rounded-xl border bg-background p-6 text-sm leading-relaxed sm:p-8">
      <header className="space-y-2">
        <h1 className="text-2xl font-semibold tracking-tight">{title}</h1>
        <p className="text-muted-foreground">Última atualização: {updated}</p>
        <p role="note" className="flex items-start gap-2 rounded-lg border border-amber-500/40 bg-amber-500/10 p-3 text-amber-900 dark:text-amber-200">
          <TriangleAlert className="mt-0.5 size-4 shrink-0" aria-hidden />
          Modelo preliminar. Este texto descreve como o sistema trata os dados, mas ainda precisa ser revisado por
          assessoria jurídica, e os campos entre colchetes precisam ser preenchidos antes do uso comercial.
        </p>
      </header>
      <div className="space-y-6 [&_h2]:text-base [&_h2]:font-semibold [&_li]:ml-5 [&_li]:list-disc [&_section]:space-y-2">
        {children}
      </div>
    </article>
  );
}
