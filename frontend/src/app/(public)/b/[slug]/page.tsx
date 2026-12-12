import type { Metadata } from "next";
import { Suspense } from "react";
import { Skeleton } from "@/components/ui/skeleton";
import { BookingFlow } from "./booking-flow";

export const metadata: Metadata = {
  title: "Agende seu horário",
  description: "Escolha o serviço, o profissional e o horário. Sem cadastro.",
  referrer: "strict-origin-when-cross-origin",
};

export default function PublicBookingPage({ params }: { params: Promise<{ slug: string }> }) {
  return (
    <Suspense fallback={<Skeleton className="h-[32rem] w-full" />}>
      {params.then(({ slug }) => <BookingFlow slug={slug} />)}
    </Suspense>
  );
}
