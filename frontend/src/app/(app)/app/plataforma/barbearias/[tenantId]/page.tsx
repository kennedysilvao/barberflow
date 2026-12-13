import { Suspense } from "react";
import { Skeleton } from "@/components/ui/skeleton";
import { TenantAdminDetail } from "./tenant-admin-detail";

/** O ID só é conhecido na requisição: a leitura de params fica dentro do Suspense (Cache Components). */
export default function PlatformTenantPage({ params }: { params: Promise<{ tenantId: string }> }) {
  return (
    <Suspense fallback={<Skeleton className="h-96 w-full max-w-5xl" />}>
      {params.then(({ tenantId }) => <TenantAdminDetail tenantId={tenantId} />)}
    </Suspense>
  );
}
