import { Suspense } from "react";
import { Skeleton } from "@/components/ui/skeleton";
import { CustomerDetail } from "./customer-detail";

/** O ID só é conhecido na requisição: a leitura de params fica dentro do Suspense (Cache Components). */
export default function CustomerPage({ params }: { params: Promise<{ id: string }> }) {
  return (
    <Suspense fallback={<Skeleton className="h-96 w-full max-w-4xl" />}>
      {params.then(({ id }) => <CustomerDetail id={id} />)}
    </Suspense>
  );
}
