import { CheckCircle2, CircleAlert, CircleDashed, Clock } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { cn } from "@/lib/utils";
import { INTEGRATION_LABEL, type IntegrationStatus, templateStatusLabel } from "@/lib/whatsapp";

const TONE = {
  ok: "border-emerald-200 bg-emerald-50 text-emerald-800 dark:border-emerald-900 dark:bg-emerald-950 dark:text-emerald-200",
  wait: "border-amber-200 bg-amber-50 text-amber-900 dark:border-amber-900 dark:bg-amber-950 dark:text-amber-200",
  bad: "border-red-200 bg-red-50 text-red-800 dark:border-red-900 dark:bg-red-950 dark:text-red-200",
  muted: "text-muted-foreground",
} as const;

export type Tone = keyof typeof TONE;

export function ToneBadge({ tone, children }: { tone: Tone; children: React.ReactNode }) {
  return <Badge variant="outline" className={cn("font-normal", TONE[tone])}>{children}</Badge>;
}

export function IntegrationBadge({ status }: { status: IntegrationStatus }) {
  const tone: Tone = status === "CONNECTED" ? "ok" : status === "ERROR" ? "bad" : status === "PENDING" ? "wait" : "muted";
  const Icon = status === "CONNECTED" ? CheckCircle2 : status === "ERROR" ? CircleAlert : status === "PENDING" ? Clock : CircleDashed;
  return (
    <ToneBadge tone={tone}>
      <Icon className="size-3.5" aria-hidden />
      {INTEGRATION_LABEL[status]}
    </ToneBadge>
  );
}

export function TemplateStatusBadge({ status }: { status: string | null }) {
  const tone: Tone = status === "APPROVED" ? "ok" : !status ? "muted" : status === "PENDING" ? "wait" : "bad";
  return <ToneBadge tone={tone}>{templateStatusLabel(status)}</ToneBadge>;
}
