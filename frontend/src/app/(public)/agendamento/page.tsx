import type { Metadata } from "next";
import { ManageBooking } from "./manage-booking";

export const metadata: Metadata = {
  title: "Meu agendamento",
  robots: { index: false, follow: false },
  referrer: "no-referrer",
};

export default function ManageBookingPage() {
  return <ManageBooking />;
}
