import { Suspense } from "react";
import { Skeleton } from "@/components/ui/skeleton";
import { PlatformWhatsAppDetail } from "./platform-whatsapp-detail";

/** O ID só é conhecido na requisição: a leitura de params fica dentro do Suspense (Cache Components). */
export default function PlatformWhatsAppTenantPage({ params }: { params: Promise<{ tenantId: string }> }) {
  return (
    <Suspense fallback={<Skeleton className="h-96 w-full max-w-4xl" />}>
      {params.then(({ tenantId }) => <PlatformWhatsAppDetail tenantId={tenantId} />)}
    </Suspense>
  );
}
