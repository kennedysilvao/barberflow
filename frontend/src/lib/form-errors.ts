import type { FieldValues, Path, UseFormSetError } from "react-hook-form";
import { toast } from "sonner";
import { ApiError } from "@/lib/api";

/**
 * Leva o erro da API para o formulário: erros por campo aparecem no campo;
 * os demais viram mensagem geral (retornada) ou toast.
 */
export function applyApiError<T extends FieldValues>(
  error: unknown,
  setError: UseFormSetError<T>,
  fieldsByCode: Partial<Record<string, Path<T>>> = {},
): string | null {
  if (!(error instanceof ApiError)) {
    toast.error("Ocorreu um erro inesperado. Tente novamente.");
    return null;
  }
  const entries = Object.entries(error.fieldErrors);
  if (entries.length > 0) {
    entries.forEach(([field, message]) => setError(field as Path<T>, { message }));
    return null;
  }
  const field = fieldsByCode[error.code];
  if (field) {
    setError(field, { message: error.message });
    return null;
  }
  return error.message;
}
