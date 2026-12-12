import type { Metadata } from "next";
import { RegisterForm } from "./register-form";

export const metadata: Metadata = { title: "Cadastrar barbearia" };

export default function RegisterPage() {
  return (
    <div className="space-y-6">
      <div className="space-y-1.5">
        <h1 className="text-2xl font-semibold tracking-tight">Cadastre sua barbearia</h1>
        <p className="text-sm text-muted-foreground">Leva menos de dois minutos. Você poderá completar os dados depois.</p>
      </div>
      <RegisterForm />
    </div>
  );
}
