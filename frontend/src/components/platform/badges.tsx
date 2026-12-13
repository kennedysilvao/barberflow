import { ToneBadge, type Tone } from "@/components/whatsapp/badges";
import { SUBSCRIPTION_LABEL, type SubscriptionStatus, TENANT_STATUS_LABEL, type TenantStatus } from "@/lib/platform";

export function TenantStatusBadge({ status }: { status: TenantStatus }) {
  const tone: Tone = status === "ACTIVE" ? "ok" : status === "BLOCKED" ? "bad" : "muted";
  return <ToneBadge tone={tone}>{TENANT_STATUS_LABEL[status]}</ToneBadge>;
}

export function SubscriptionBadge({ status }: { status: SubscriptionStatus | null | undefined }) {
  if (!status) return <ToneBadge tone="muted">Sem assinatura</ToneBadge>;
  const tone: Tone = status === "ACTIVE" ? "ok" : status === "TRIAL" ? "wait" : status === "PAST_DUE" ? "bad" : "muted";
  return <ToneBadge tone={tone}>{SUBSCRIPTION_LABEL[status]}</ToneBadge>;
}
