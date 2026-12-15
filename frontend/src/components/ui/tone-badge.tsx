import { Badge } from "@/components/ui/badge";
import { cn } from "@/lib/utils";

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
