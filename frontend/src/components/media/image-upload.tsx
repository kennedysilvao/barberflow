"use client";

import { useRef } from "react";
import { ImageIcon, Loader2, Trash2, Upload } from "lucide-react";
import { toast } from "sonner";
import { Button } from "@/components/ui/button";
import { ApiError } from "@/lib/api";
import { cn } from "@/lib/utils";

const MAX_BYTES = 5 * 1024 * 1024;
const ACCEPTED = ["image/png", "image/jpeg"];

/**
 * Envio de imagem (logo/foto). A validação aqui é só conveniência: o servidor
 * confere o conteúdo do arquivo, remove metadados e reduz o tamanho.
 */
export function ImageUpload({ url, alt, shape = "square", disabled, uploading, removing, onUpload, onRemove }: {
  url: string | null;
  alt: string;
  shape?: "square" | "circle";
  disabled?: boolean;
  uploading?: boolean;
  removing?: boolean;
  onUpload: (file: File) => Promise<unknown>;
  onRemove: () => Promise<unknown>;
}) {
  const input = useRef<HTMLInputElement>(null);

  const handleFile = async (file: File | undefined) => {
    if (input.current) input.current.value = "";
    if (!file) return;
    if (!ACCEPTED.includes(file.type)) {
      toast.error("Envie uma imagem PNG ou JPEG.");
      return;
    }
    if (file.size > MAX_BYTES) {
      toast.error("A imagem deve ter no máximo 5 MB.");
      return;
    }
    try {
      await onUpload(file);
      toast.success("Imagem atualizada.");
    } catch (e) {
      toast.error(e instanceof ApiError ? e.message : "Não foi possível enviar a imagem.");
    }
  };

  const handleRemove = async () => {
    try {
      await onRemove();
      toast.success("Imagem removida.");
    } catch (e) {
      toast.error(e instanceof ApiError ? e.message : "Não foi possível remover a imagem.");
    }
  };

  return (
    <div className="flex items-center gap-4">
      <div className={cn("flex size-20 shrink-0 items-center justify-center overflow-hidden border bg-muted",
        shape === "circle" ? "rounded-full" : "rounded-xl")}>
        {url ? (
          // eslint-disable-next-line @next/next/no-img-element -- imagem autenticada servida pela API
          <img src={url} alt={alt} className="size-full object-cover" />
        ) : (
          <ImageIcon className="size-7 text-muted-foreground" aria-hidden />
        )}
      </div>
      {!disabled && (
        <div className="flex flex-col gap-2">
          <div className="flex flex-wrap gap-2">
            <Button type="button" variant="outline" size="sm" disabled={uploading || removing}
              onClick={() => input.current?.click()}>
              {uploading ? <Loader2 className="animate-spin" aria-hidden /> : <Upload aria-hidden />}
              {url ? "Trocar imagem" : "Enviar imagem"}
            </Button>
            {url && (
              <Button type="button" variant="ghost" size="sm" disabled={uploading || removing} onClick={handleRemove}>
                {removing ? <Loader2 className="animate-spin" aria-hidden /> : <Trash2 aria-hidden />}
                Remover
              </Button>
            )}
          </div>
          <p className="text-xs text-muted-foreground">PNG ou JPEG, até 5 MB.</p>
          <input ref={input} type="file" accept={ACCEPTED.join(",")} className="hidden"
            onChange={(e) => handleFile(e.target.files?.[0])} />
        </div>
      )}
    </div>
  );
}
