"use client";

import { useId } from "react";
import type { FieldError, UseFormRegisterReturn } from "react-hook-form";
import { Label } from "@/components/ui/label";
import { Textarea } from "@/components/ui/textarea";

interface TextareaFieldProps extends Omit<React.ComponentProps<"textarea">, "name" | "onChange" | "onBlur" | "ref"> {
  label: string;
  registration: UseFormRegisterReturn;
  error?: FieldError;
  hint?: React.ReactNode;
}

export function TextareaField({ label, registration, error, hint, ...props }: TextareaFieldProps) {
  const id = useId();
  const describedBy = error ? `${id}-error` : hint ? `${id}-hint` : undefined;
  return (
    <div className="grid gap-1.5">
      <Label htmlFor={id}>{label}</Label>
      <Textarea id={id} aria-invalid={!!error} aria-describedby={describedBy} {...props} {...registration} />
      {error ? (
        <p id={`${id}-error`} role="alert" className="text-sm text-destructive">{error.message}</p>
      ) : hint ? (
        <p id={`${id}-hint`} className="text-sm text-muted-foreground">{hint}</p>
      ) : null}
    </div>
  );
}
