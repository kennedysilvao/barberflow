import { Scissors } from "lucide-react";
import { cn } from "cn";

export function Logo({ className, inverted = false }: { className?: string; inverted?: boolean }) {
  return (
    <span className={cn("inline-flex items-center gap-2 font-semibold tracking-tight", className)}>
      <span
        className={cn(
          "flex size-8 items-center justify-center rounded-lg",
          inverted ? "bg-gold text-gold-foreground" : "bg-primary text-gold",
        )}
      >
        <Scissors className="size-4" aria-hidden />
      </span>
      <span className="text-lg">
        Barbly<span className="text-gold">Digital</span>
      </span>
    </span>
  );
}
