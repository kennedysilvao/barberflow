"use client";

import { useMemo, useRef, useState } from "react";
import Link from "next/link";
import { CalendarCheck, Check, Clock, Copy, Loader2, MapPin, Phone, Users } from "lucide-react";
import { toast } from "sonner";
import { TimeSlots } from "@/components/appointments/time-slots";
import { BarberAvatar } from "@/components/barbers/barber-avatar";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Skeleton } from "@/components/ui/skeleton";
import { Textarea } from "@/components/ui/textarea";
import { ApiError } from "@/lib/api";
import {
  addDaysIso,
  datePart,
  dayOfMonth,
  formatDayLong,
  formatDuration,
  formatMoney,
  formatPhone,
  formatWeekdayShort,
  hhmm,
  isoWeekday,
  maskPhone,
  timePart,
  WEEKDAYS,
} from "@/lib/format";
import {
  type Confirmation,
  manageLink,
  type PublicBarbershop,
  useBookOnline,
  usePublicAvailability,
  usePublicBarbershop,
} from "@/lib/public-booking";
import { cn } from "@/lib/utils";

const ANY = "ANY";

export function BookingFlow({ slug }: { slug: string }) {
  const { data: shop, isPending, error } = usePublicBarbershop(slug);

  if (isPending) return <Skeleton className="h-[32rem] w-full" />;
  if (error || !shop) {
    const notFound = error instanceof ApiError && error.status === 404;
    return (
      <Card>
        <CardContent className="py-10 text-center">
          <p className="font-medium">{notFound ? "Barbearia não encontrada" : "Não foi possível carregar a página"}</p>
          <p className="mt-1 text-sm text-muted-foreground">
            {notFound ? "Confira o endereço com a barbearia." : "Tente novamente em instantes."}
          </p>
        </CardContent>
      </Card>
    );
  }
  return <Flow shop={shop} />;
}

function Flow({ shop }: { shop: PublicBarbershop }) {
  const [serviceId, setServiceId] = useState<string | null>(null);
  const [barberId, setBarberId] = useState<string | null>(null);
  const [date, setDate] = useState<string | null>(null);
  const [time, setTime] = useState<string | null>(null);
  const [confirmation, setConfirmation] = useState<Confirmation | null>(null);
  const barberRef = useRef<HTMLElement>(null);
  const dateRef = useRef<HTMLElement>(null);
  const formRef = useRef<HTMLElement>(null);

  const service = shop.services.find((s) => s.id === serviceId) ?? null;
  const barbers = service ? shop.barbers.filter((b) => service.barberIds.includes(b.id)) : [];
  const openWeekdays = useMemo(() => new Set(shop.businessHours.map((h) => h.weekday)), [shop.businessHours]);
  const days = useMemo(() => Array.from({ length: shop.policy.maxDaysAhead + 1 }, (_, i) => addDaysIso(shop.today, i)),
    [shop.today, shop.policy.maxDaysAhead]);

  const scrollTo = (ref: React.RefObject<HTMLElement | null>) =>
    setTimeout(() => ref.current?.scrollIntoView({ behavior: "smooth", block: "start" }), 50);

  const reset = () => {
    setConfirmation(null);
    setServiceId(null);
    setBarberId(null);
    setDate(null);
    setTime(null);
    window.scrollTo({ top: 0, behavior: "smooth" });
  };

  if (confirmation) return <Confirmed shop={shop} confirmation={confirmation} onAgain={reset} />;

  return (
    <div className="space-y-6">
      <ShopHeader shop={shop} />

      {shop.services.length === 0 ? (
        <Card><CardContent className="py-10 text-center text-sm text-muted-foreground">
          Esta barbearia ainda não abriu a agenda online.
        </CardContent></Card>
      ) : (
        <>
          <Step number={1} title="Escolha o serviço">
            <div className="grid gap-2">
              {shop.services.map((s) => (
                <Choice key={s.id} selected={serviceId === s.id}
                  onClick={() => { setServiceId(s.id); setBarberId(null); setTime(null); scrollTo(barberRef); }}>
                  <div className="min-w-0 flex-1">
                    <p className="font-medium">{s.name}</p>
                    {s.description && <p className="line-clamp-2 text-sm text-muted-foreground">{s.description}</p>}
                    <p className="mt-0.5 flex items-center gap-1 text-sm text-muted-foreground"><Clock className="size-3.5" aria-hidden /> {formatDuration(s.durationMinutes)}</p>
                  </div>
                  <p className="shrink-0 font-semibold tabular-nums">{formatMoney(s.priceCents)}</p>
                </Choice>
              ))}
            </div>
          </Step>

          {service && (
            <Step number={2} title="Escolha o profissional" ref={barberRef}>
              <div className="grid gap-2 sm:grid-cols-2">
                <Choice selected={barberId === ANY} onClick={() => { setBarberId(ANY); setTime(null); scrollTo(dateRef); }}>
                  <span className="flex size-10 items-center justify-center rounded-full bg-muted"><Users className="size-5 text-muted-foreground" aria-hidden /></span>
                  <div><p className="font-medium">Qualquer profissional</p><p className="text-sm text-muted-foreground">Mais horários disponíveis</p></div>
                </Choice>
                {barbers.map((b) => (
                  <Choice key={b.id} selected={barberId === b.id} onClick={() => { setBarberId(b.id); setTime(null); scrollTo(dateRef); }}>
                    <BarberAvatar name={b.name} photoUrl={b.photoUrl} />
                    <div className="min-w-0"><p className="font-medium">{b.name}</p>
                      {b.bio && <p className="line-clamp-1 text-sm text-muted-foreground">{b.bio}</p>}</div>
                  </Choice>
                ))}
              </div>
            </Step>
          )}

          {service && barberId && (
            <Step number={3} title="Escolha o dia e o horário" ref={dateRef}>
              <div className="-mx-4 flex snap-x gap-2 overflow-x-auto px-4 pb-2" role="radiogroup" aria-label="Dia">
                {days.map((d) => {
                  const closed = !openWeekdays.has(isoWeekday(d));
                  return (
                    <button key={d} type="button" role="radio" aria-checked={date === d} disabled={closed}
                      aria-label={`${formatDayLong(d)}${closed ? " (fechado)" : ""}`}
                      onClick={() => { setDate(d); setTime(null); }}
                      className={cn("flex w-16 shrink-0 snap-start flex-col items-center rounded-lg border py-2 transition-colors focus-visible:ring-2 focus-visible:ring-ring focus-visible:outline-none disabled:opacity-40",
                        date === d ? "border-primary bg-primary text-primary-foreground" : "bg-card hover:bg-muted")}>
                      <span className="text-xs uppercase">{d === shop.today ? "hoje" : formatWeekdayShort(d)}</span>
                      <span className="text-lg font-semibold tabular-nums">{dayOfMonth(d)}</span>
                    </button>
                  );
                })}
              </div>
              {date && (
                <Times slug={shop.slug} serviceId={service.id} barberId={barberId === ANY ? null : barberId} date={date}
                  value={time} onChange={(t) => { setTime(t); scrollTo(formRef); }} />
              )}
            </Step>
          )}

          {service && barberId && date && time && (
            <Step number={4} title="Seus dados" ref={formRef}>
              <BookingForm shop={shop} serviceId={service.id} barberId={barberId === ANY ? null : barberId}
                date={date} time={time} summary={`${service.name} · ${formatDayLong(date)} às ${time}`}
                onBooked={setConfirmation} onSlotLost={() => { setTime(null); scrollTo(dateRef); }} />
            </Step>
          )}
        </>
      )}
    </div>
  );
}

function ShopHeader({ shop }: { shop: PublicBarbershop }) {
  const a = shop.address;
  const street = [a.street, a.number].filter(Boolean).join(", ");
  const place = [street, a.district, [a.city, a.state].filter(Boolean).join(" - ")].filter(Boolean).join(" · ");
  const hoursByDay = WEEKDAYS.map((w, i) => ({ label: w.label, hours: shop.businessHours.find((h) => h.weekday === i + 1) }));
  return (
    <header className="space-y-4">
      <div className="flex items-center gap-4">
        {shop.logoUrl ? (
          // eslint-disable-next-line @next/next/no-img-element -- imagem pública servida pela API
          <img src={shop.logoUrl} alt="" className="size-16 shrink-0 rounded-xl border bg-card object-cover" />
        ) : (
          <span className="flex size-16 shrink-0 items-center justify-center rounded-xl bg-primary text-2xl font-semibold text-primary-foreground">
            {shop.name.slice(0, 1)}
          </span>
        )}
        <div className="min-w-0">
          <h1 className="text-xl font-semibold tracking-tight sm:text-2xl">{shop.name}</h1>
          {shop.description && <p className="line-clamp-2 text-sm text-muted-foreground">{shop.description}</p>}
        </div>
      </div>
      <div className="flex flex-col gap-1 text-sm text-muted-foreground">
        {place && <p className="flex items-start gap-2"><MapPin className="mt-0.5 size-4 shrink-0" aria-hidden />{place}</p>}
        {shop.phone && (
          <p className="flex items-center gap-2"><Phone className="size-4 shrink-0" aria-hidden />
            <a href={`tel:${shop.phone.replace(/\D/g, "")}`} className="underline-offset-4 hover:underline">
              {formatPhone(shop.phone)}
            </a>
          </p>
        )}
        <details className="group">
          <summary className="flex cursor-pointer list-none items-center gap-2"><Clock className="size-4 shrink-0" aria-hidden />
            <span className="underline-offset-4 group-open:underline">Horário de funcionamento</span></summary>
          <dl className="mt-2 grid grid-cols-[auto_1fr] gap-x-4 gap-y-1 pl-6">
            {hoursByDay.map((d) => (
              <div key={d.label} className="contents">
                <dt>{d.label}</dt>
                <dd className="tabular-nums">{d.hours ? `${hhmm(d.hours.start)} – ${hhmm(d.hours.end)}` : "Fechado"}</dd>
              </div>
            ))}
          </dl>
        </details>
      </div>
    </header>
  );
}

function Step({ number, title, children, ref }: {
  number: number;
  title: string;
  children: React.ReactNode;
  ref?: React.Ref<HTMLElement>;
}) {
  return (
    <section ref={ref} className="scroll-mt-4 space-y-3" aria-labelledby={`step-${number}`}>
      <h2 id={`step-${number}`} className="flex items-center gap-2 text-base font-semibold">
        <span className="flex size-6 items-center justify-center rounded-full bg-primary text-xs text-primary-foreground">{number}</span>
        {title}
      </h2>
      {children}
    </section>
  );
}

function Choice({ selected, onClick, children }: { selected: boolean; onClick: () => void; children: React.ReactNode }) {
  return (
    <button type="button" onClick={onClick} aria-pressed={selected}
      className={cn("flex min-h-14 w-full items-center gap-3 rounded-xl border bg-card p-3 text-left transition-colors focus-visible:ring-2 focus-visible:ring-ring focus-visible:outline-none",
        selected ? "border-primary ring-1 ring-primary" : "hover:bg-muted/60")}>
      {children}
      {selected && <Check className="ml-auto size-5 shrink-0 text-primary" aria-hidden />}
    </button>
  );
}

function Times({ slug, serviceId, barberId, date, value, onChange }: {
  slug: string;
  serviceId: string;
  barberId: string | null;
  date: string;
  value: string | null;
  onChange: (t: string) => void;
}) {
  const { data, isPending, isError } = usePublicAvailability(slug, serviceId, barberId, date);
  if (isPending) return <p className="flex items-center gap-2 py-4 text-sm text-muted-foreground"><Loader2 className="size-4 animate-spin" aria-hidden /> Buscando horários…</p>;
  if (isError) return <Alert variant="destructive"><AlertDescription>Não foi possível carregar os horários.</AlertDescription></Alert>;
  if (data.times.length === 0) {
    return <p className="rounded-lg border border-dashed bg-card p-4 text-center text-sm text-muted-foreground">Sem horários livres neste dia. Escolha outra data.</p>;
  }
  return <TimeSlots times={data.times} value={value} onChange={onChange} size="large" />;
}

function BookingForm({ shop, serviceId, barberId, date, time, summary, onBooked, onSlotLost }: {
  shop: PublicBarbershop;
  serviceId: string;
  barberId: string | null;
  date: string;
  time: string;
  summary: string;
  onBooked: (c: Confirmation) => void;
  onSlotLost: () => void;
}) {
  const book = useBookOnline(shop.slug);
  const [requestId] = useState(() => crypto.randomUUID());
  const [name, setName] = useState("");
  const [phone, setPhone] = useState("");
  const [email, setEmail] = useState("");
  const [notes, setNotes] = useState("");
  const [errors, setErrors] = useState<{ name?: string; phone?: string; email?: string }>({});
  const [formError, setFormError] = useState<string | null>(null);

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    setFormError(null);
    const digits = phone.replace(/\D/g, "");
    const trimmedEmail = email.trim();
    const next = {
      name: name.trim().length < 2 ? "Informe seu nome." : undefined,
      phone: digits.length < 10 || digits.length > 11 ? "Informe DDD e número." : undefined,
      email: !trimmedEmail ? "Informe seu e-mail."
        : !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(trimmedEmail) ? "E-mail inválido." : undefined,
    };
    setErrors(next);
    if (next.name || next.phone || next.email) return;
    try {
      const confirmation = await book.mutateAsync({ serviceId, barberId, date, time, name: name.trim(), phone,
        email: trimmedEmail, notes: notes.trim() || null, requestId });
      onBooked(confirmation);
    } catch (err) {
      if (err instanceof ApiError && ["SLOT_UNAVAILABLE", "TOO_SOON"].includes(err.code)) {
        toast.error(err.message);
        onSlotLost();
        return;
      }
      if (err instanceof ApiError && err.code === "INVALID_PHONE") {
        setErrors({ phone: err.message });
        return;
      }
      const emailError = err instanceof ApiError ? err.fieldErrors.email : undefined;
      if (emailError) {
        setErrors({ email: emailError });
        return;
      }
      setFormError(err instanceof ApiError ? err.message : "Não foi possível concluir o agendamento.");
    }
  };

  return (
    <Card>
      <CardContent className="space-y-4">
        <p className="rounded-lg bg-muted/60 p-3 text-sm first-letter:uppercase">{summary}</p>
        <form onSubmit={submit} noValidate className="space-y-4">
          {formError && <Alert variant="destructive"><AlertDescription>{formError}</AlertDescription></Alert>}
          <div className="grid gap-1.5">
            <Label htmlFor="b-name">Nome</Label>
            <Input id="b-name" autoComplete="name" className="h-11" value={name} maxLength={120}
              aria-invalid={!!errors.name} aria-describedby={errors.name ? "b-name-error" : undefined}
              onChange={(e) => setName(e.target.value)} />
            {errors.name && <p id="b-name-error" role="alert" className="text-sm text-destructive">{errors.name}</p>}
          </div>
          <div className="grid gap-1.5">
            <Label htmlFor="b-phone">Telefone</Label>
            <Input id="b-phone" type="tel" inputMode="tel" autoComplete="tel-national" placeholder="(11) 98888-7777"
              className="h-11" value={phone} aria-invalid={!!errors.phone}
              aria-describedby={errors.phone ? "b-phone-error" : "b-phone-hint"}
              onChange={(e) => setPhone(maskPhone(e.target.value))} />
            {errors.phone
              ? <p id="b-phone-error" role="alert" className="text-sm text-destructive">{errors.phone}</p>
              : <p id="b-phone-hint" className="text-sm text-muted-foreground">Apenas para a barbearia falar com você, se precisar.</p>}
          </div>
          <div className="grid gap-1.5">
            <Label htmlFor="b-email">E-mail</Label>
            <Input id="b-email" type="email" inputMode="email" autoComplete="email" placeholder="voce@exemplo.com"
              className="h-11" value={email} maxLength={254} aria-invalid={!!errors.email}
              aria-describedby={errors.email ? "b-email-error" : "b-email-hint"}
              onChange={(e) => setEmail(e.target.value)} />
            {errors.email
              ? <p id="b-email-error" role="alert" className="text-sm text-destructive">{errors.email}</p>
              : <p id="b-email-hint" className="text-sm text-muted-foreground">
                  Você recebe a confirmação e os lembretes de {shop.name} neste e-mail.
                </p>}
          </div>
          <div className="grid gap-1.5">
            <Label htmlFor="b-notes">Observação (opcional)</Label>
            <Textarea id="b-notes" rows={2} maxLength={300} value={notes} onChange={(e) => setNotes(e.target.value)} />
          </div>
          <Button type="submit" className="h-11 w-full text-base" disabled={book.isPending}>
            {book.isPending && <Loader2 className="animate-spin" aria-hidden />} Confirmar agendamento
          </Button>
          <p className="text-center text-xs text-muted-foreground">
            Usamos seu nome, telefone e e-mail apenas para os atendimentos na barbearia.{" "}
            <Link href="/privacidade" className="underline underline-offset-4">Política de privacidade</Link>
          </p>
        </form>
      </CardContent>
    </Card>
  );
}

function Confirmed({ shop, confirmation, onAgain }: { shop: PublicBarbershop; confirmation: Confirmation; onAgain: () => void }) {
  const b = confirmation.booking;
  const link = manageLink(confirmation.manageToken);
  const pending = b.status === "PENDING";
  const copy = async () => {
    try {
      await navigator.clipboard.writeText(link);
      toast.success("Link copiado.");
    } catch {
      toast.error("Não foi possível copiar. Selecione o link e copie manualmente.");
    }
  };
  return (
    <div className="space-y-6">
      <Card>
        <CardContent className="space-y-5 py-2 text-center">
          <span className="mx-auto flex size-14 items-center justify-center rounded-full bg-emerald-100 text-emerald-700 dark:bg-emerald-950 dark:text-emerald-300">
            <CalendarCheck className="size-7" aria-hidden />
          </span>
          <div className="space-y-1" aria-live="polite">
            <h1 className="text-xl font-semibold">{pending ? "Pedido enviado!" : "Horário confirmado!"}</h1>
            <p className="text-sm text-muted-foreground">
              {pending ? `${shop.name} vai confirmar o seu horário.` : `Te esperamos em ${shop.name}, ${b.customerName.split(" ")[0]}.`}
            </p>
          </div>
          <dl className="grid gap-2 rounded-lg bg-muted/60 p-4 text-left text-sm">
            <div className="flex justify-between gap-3"><dt className="text-muted-foreground">Quando</dt>
              <dd className="text-right font-medium first-letter:uppercase">{formatDayLong(datePart(b.startsAt))}, {timePart(b.startsAt)}</dd></div>
            <div className="flex justify-between gap-3"><dt className="text-muted-foreground">Serviço</dt><dd className="text-right">{b.serviceName}</dd></div>
            <div className="flex justify-between gap-3"><dt className="text-muted-foreground">Profissional</dt><dd className="text-right">{b.barberName}</dd></div>
            <div className="flex justify-between gap-3"><dt className="text-muted-foreground">Valor</dt><dd className="text-right tabular-nums">{formatMoney(b.priceCents)}</dd></div>
          </dl>
          <div className="space-y-2 text-left">
            <p className="text-sm font-medium">Guarde este link para consultar ou cancelar:</p>
            <div className="flex gap-2">
              <Input readOnly value={link} aria-label="Link do agendamento" className="h-10 font-mono text-xs" onFocus={(e) => e.target.select()} />
              <Button type="button" variant="outline" className="h-10" onClick={copy}><Copy aria-hidden /> Copiar</Button>
            </div>
            {shop.policy.cancellationMinHours > 0 && (
              <p className="text-xs text-muted-foreground">Cancelamentos online até {shop.policy.cancellationMinHours} h antes do horário.</p>
            )}
          </div>
        </CardContent>
      </Card>
      <div className="flex flex-col gap-2 sm:flex-row sm:justify-center">
        <Button variant="outline" onClick={onAgain}>Fazer outro agendamento</Button>
        <Button variant="ghost" asChild><Link href={link.replace(window.location.origin, "")}>Ver meu agendamento</Link></Button>
      </div>
    </div>
  );
}
