/** Variáveis que o BarberFlow preenche no corpo de todos os modelos, nesta ordem. */
export const TEMPLATE_VARIABLES = [
  "{{1}} primeiro nome do cliente",
  "{{2}} nome da barbearia",
  "{{3}} serviço",
  "{{4}} data (dd/mm/aaaa)",
  "{{5}} horário (hh:mm)",
  "{{6}} profissional",
];

export function TemplateVariablesHelp() {
  return (
    <details className="rounded-lg border bg-muted/30 p-3 text-sm">
      <summary className="cursor-pointer font-medium">Como criar os modelos na Meta</summary>
      <div className="mt-2 space-y-2 text-muted-foreground">
        <p>
          Cada modelo precisa ser criado e aprovado no WhatsApp Manager, na categoria <strong>Utilidade</strong>,
          com exatamente estas 6 variáveis no corpo:
        </p>
        <ul className="list-inside list-disc">
          {TEMPLATE_VARIABLES.map((v) => <li key={v}>{v}</li>)}
        </ul>
        <p>
          Exemplo de lembrete: “Olá, {"{{1}}"}! Lembrete do seu horário na {"{{2}}"}: {"{{3}}"} em {"{{4}}"} às {"{{5}}"} com {"{{6}}"}.”
        </p>
      </div>
    </details>
  );
}
