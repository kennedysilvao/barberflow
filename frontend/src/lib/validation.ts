import { z } from "zod";

/** Regras espelhadas do backend (PasswordPolicy / SlugPolicy). O backend sempre valida de novo. */

export const emailSchema = z.string().trim().min(1, "Informe o e-mail.").pipe(z.email("E-mail inválido."));

export const passwordSchema = z
  .string()
  .min(8, "A senha deve ter pelo menos 8 caracteres.")
  .max(128, "A senha deve ter no máximo 128 caracteres.")
  .refine((v) => /\p{L}/u.test(v) && /\d/.test(v), "A senha deve conter letras e números.");

export const slugSchema = z
  .string()
  .trim()
  .min(3, "Use pelo menos 3 caracteres.")
  .max(50, "Use no máximo 50 caracteres.")
  .regex(/^[a-z0-9]([a-z0-9-]*[a-z0-9])?$/, "Use apenas letras minúsculas, números e hífens.");

/** Converte um nome em sugestão de endereço: "Barbearia do Zé" → "barbearia-do-ze". */
export function toSlug(value: string): string {
  return value
    .normalize("NFD")
    .replace(/\p{M}/gu, "")
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, "-")
    .replace(/^-+|-+$/g, "")
    .slice(0, 50);
}
