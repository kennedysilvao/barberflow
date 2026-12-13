package br.com.barberflow.support;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Simulador local da Graph API usado nos testes (a suíte nunca depende de uma conta
 * real). Reproduz o formato documentado das rotas usadas pelo BarberFlow; as contas
 * e números são cadastrados pelo próprio teste.
 */
public class MetaStub {

    private static final JsonMapper JSON = JsonMapper.shared();
    private static final Pattern PHONE = Pattern.compile("^/v[0-9.]+/([0-9]+)$");
    private static final Pattern MESSAGES = Pattern.compile("^/v[0-9.]+/([0-9]+)/messages$");
    private static final Pattern WABA_EDGE = Pattern.compile("^/v[0-9.]+/([0-9]+)/(phone_numbers|message_templates)$");

    public record Account(String businessAccountId, String phoneNumberId, String token, String displayPhoneNumber,
                          List<Map<String, String>> templates) {}

    public record Recorded(String method, String path, String query, String authorization, JsonNode body) {}

    /** Resposta forçada para os próximos envios de um número. */
    public record Failure(int status, int code, String title) {}

    private final HttpServer server;
    private final Map<String, Account> byPhone = new ConcurrentHashMap<>();
    private final Map<String, Account> byWaba = new ConcurrentHashMap<>();
    private final Map<String, Deque<Failure>> sendFailures = new ConcurrentHashMap<>();
    private final List<Recorded> requests = new CopyOnWriteArrayList<>();
    private final AtomicInteger sequence = new AtomicInteger();

    public MetaStub() {
        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        server.createContext("/", this::handle);
        server.setExecutor(java.util.concurrent.Executors.newFixedThreadPool(8));
        server.start();
    }

    public String baseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    /** Conta com os quatro modelos padrão aprovados em pt_BR. */
    public Account register(String businessAccountId, String phoneNumberId, String token) {
        List<Map<String, String>> templates = new ArrayList<>();
        for (String name : List.of("appointment_confirmation", "appointment_reminder", "appointment_cancelled",
                "appointment_rescheduled")) {
            templates.add(Map.of("name", name, "language", "pt_BR", "status", "APPROVED", "id", "1" + sequence.incrementAndGet()));
        }
        Account account = new Account(businessAccountId, phoneNumberId, token, "+55 11 4000-" + phoneNumberId.substring(phoneNumberId.length() - 4),
                templates);
        byPhone.put(phoneNumberId, account);
        byWaba.put(businessAccountId, account);
        return account;
    }

    public void failNextSends(String phoneNumberId, Failure... failures) {
        sendFailures.computeIfAbsent(phoneNumberId, k -> new ConcurrentLinkedDeque<>()).addAll(List.of(failures));
    }

    public List<Recorded> sends(String phoneNumberId) {
        return requests.stream().filter(r -> r.method().equals("POST") && r.path().endsWith("/" + phoneNumberId + "/messages"))
                .toList();
    }

    public List<Recorded> requests() {
        return List.copyOf(requests);
    }

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            String method = exchange.getRequestMethod();
            String path = exchange.getRequestURI().getPath();
            String query = exchange.getRequestURI().getRawQuery();
            String auth = exchange.getRequestHeaders().getFirst("Authorization");
            byte[] raw = exchange.getRequestBody().readAllBytes();
            JsonNode body = raw.length == 0 ? null : JSON.readTree(raw);
            requests.add(new Recorded(method, path, query, auth, body));

            Matcher m;
            if (method.equals("POST") && (m = MESSAGES.matcher(path)).matches()) {
                Account account = byPhone.get(m.group(1));
                if (!authorized(account, auth)) {
                    oauthError(exchange);
                    return;
                }
                Deque<Failure> failures = sendFailures.get(account.phoneNumberId());
                Failure failure = failures == null ? null : failures.poll();
                if (failure != null) {
                    respond(exchange, failure.status(), Map.of("error", Map.of("message", failure.title(),
                            "type", "OAuthException", "code", failure.code(), "fbtrace_id", "TRACE")));
                    return;
                }
                String to = body.path("to").asString();
                respond(exchange, 200, Map.of("messaging_product", "whatsapp",
                        "contacts", List.of(Map.of("input", to, "wa_id", to)),
                        "messages", List.of(Map.of("id", "wamid.TEST" + sequence.incrementAndGet()))));
                return;
            }
            if (method.equals("GET") && (m = WABA_EDGE.matcher(path)).matches()) {
                Account account = byWaba.get(m.group(1));
                if (!authorized(account, auth)) {
                    oauthError(exchange);
                    return;
                }
                Object data = m.group(2).equals("phone_numbers")
                        ? List.of(Map.of("id", account.phoneNumberId()))
                        : account.templates();
                respond(exchange, 200, Map.of("data", data));
                return;
            }
            if (method.equals("GET") && (m = PHONE.matcher(path)).matches()) {
                Account account = byPhone.get(m.group(1));
                if (!authorized(account, auth)) {
                    oauthError(exchange);
                    return;
                }
                respond(exchange, 200, Map.of("display_phone_number", account.displayPhoneNumber(),
                        "verified_name", "Barbearia Verificada", "id", account.phoneNumberId()));
                return;
            }
            respond(exchange, 404, Map.of("error", Map.of("message", "Unknown path", "code", 100)));
        }
    }

    private static boolean authorized(Account account, String header) {
        return account != null && ("Bearer " + account.token()).equals(header);
    }

    private static void oauthError(HttpExchange exchange) throws IOException {
        respond(exchange, 401, Map.of("error", Map.of("message", "Invalid OAuth access token.",
                "type", "OAuthException", "code", 190, "fbtrace_id", "TRACE")));
    }

    private static void respond(HttpExchange exchange, int status, Object body) throws IOException {
        byte[] bytes = JSON.writeValueAsString(body).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }
}
