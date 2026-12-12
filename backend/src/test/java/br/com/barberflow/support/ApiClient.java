package br.com.barberflow.support;

import java.io.IOException;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Cliente HTTP de teste que se comporta como um navegador: guarda cookies (sessão
 * e XSRF-TOKEN) e envia o header CSRF nas requisições que alteram estado.
 * Exercita a pilha real (filtros, sessão JDBC, CSRF), sem atalhos de teste.
 */
public class ApiClient {

    private static final JsonMapper JSON = JsonMapper.shared();

    private final String baseUrl;
    private final CookieManager cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
    private final HttpClient http;

    public ApiClient(int port) {
        this.baseUrl = "http://localhost:" + port;
        this.http = HttpClient.newBuilder().cookieHandler(cookies).build();
    }

    public record Response(int status, JsonNode json, HttpHeaders headers) {
        public String code() {
            return json == null ? null : json.path("code").asString();
        }
    }

    public Response get(String path) {
        return send("GET", path, null, false);
    }

    public Response post(String path, Object body) {
        return send("POST", path, body, true);
    }

    public Response put(String path, Object body) {
        return send("PUT", path, body, true);
    }

    public Response delete(String path) {
        return send("DELETE", path, null, true);
    }

    /** POST sem header CSRF, para testar a proteção. */
    public Response postWithoutCsrf(String path, Object body) {
        return send("POST", path, body, false);
    }

    public String cookie(String name) {
        List<HttpCookie> all = cookies.getCookieStore().getCookies();
        return all.stream().filter(c -> c.getName().equals(name)).map(HttpCookie::getValue).findFirst().orElse(null);
    }

    private Response send(String method, String path, Object body, boolean withCsrf) {
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl + path))
                    .header("Accept", "application/json");
            if (withCsrf) {
                if (cookie("XSRF-TOKEN") == null) {
                    send("GET", "/api/auth/csrf", null, false);
                }
                builder.header("X-XSRF-TOKEN", cookie("XSRF-TOKEN"));
            }
            if (body != null) {
                builder.header("Content-Type", "application/json");
                builder.method(method, HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body)));
            } else {
                builder.method(method, HttpRequest.BodyPublishers.noBody());
            }
            HttpResponse<String> response = http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
            JsonNode json = response.body() == null || response.body().isBlank() ? null : JSON.readTree(response.body());
            return new Response(response.statusCode(), json, response.headers());
        } catch (IOException e) {
            throw new RuntimeException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException(e);
        }
    }
}
