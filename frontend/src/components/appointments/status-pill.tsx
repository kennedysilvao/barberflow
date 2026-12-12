import { cn } from "@/lib/utils";
import { type AppointmentStatus, STATUS_LABEL } from "@/lib/appointments";

/** Cores por status; cancelado e falta ficam esmaecidos. */
export const STATUS_STYLE: Record<AppointmentStatus, string> = {
  PENDING: "border-amber-300 bg-amber-50 text-amber-900 dark:border-amber-700 dark:bg-amber-950 dark:text-amber-100",
  CONFIRMED: "border-sky-300 bg-sky-50 text-sky-900 dark:border-sky-700 dark:bg-sky-950 dark:text-sky-100",
  COMPLETED: "border-emerald-300 bg-emerald-50 text-emerald-900 dark:border-emerald-700 dark:bg-emerald-950 dark:text-emerald-100",
  CANCELLED: "border-border bg-muted text-muted-foreground line-through",
  NO_SHOW: "border-rose-300 bg-rose-50 text-rose-900 dark:border-rose-700 dark:bg-rose-950 dark:text-rose-100",
};

export function StatusPill({ status, className }: { status: AppointmentStatus; className?: string }) {
  return (
    <span className={cn("inline-flex items-center rounded-full border px-2 py-0.5 text-xs font-medium",
      STATUS_STYLE[status].replace(" line-through", ""), className)}>
      {STATUS_LABEL[status]}
    </span>
  );
}
