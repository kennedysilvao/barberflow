package br.com.barberflow.whatsapp;

import java.io.IOException;
import java.net.http.HttpClient;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Cliente HTTP da Cloud API do WhatsApp (Graph API da Meta).
 *
 * <p>O token vai somente no header {@code Authorization}; nunca em URL nem em log.
 * Paginação usa o cursor {@code after}, e não o link {@code next} (que repetiria o
 * token na URL).
 */
@Component
public class MetaCloudApiClient {

    private static final int MAX_PAGES = 20;
    private static final JsonMapper JSON = JsonMapper.shared();

    /** Dados públicos do número na Meta. */
    public record PhoneNumberInfo(String displayPhoneNumber, String verifiedName) {}

    /** Modelo de mensagem cadastrado na conta. */
    public record TemplateInfo(String name, String language, String status) {}

    private record Raw(int status, JsonNode body) {}

    private final RestClient rest;
    private final String version;

    public MetaCloudApiClient(WhatsAppProperties properties) {
        HttpClient http = HttpClient.newBuilder().connectTimeout(properties.connectTimeout()).build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(properties.readTimeout());
        this.rest = RestClient.builder().baseUrl(properties.graphBaseUrl()).requestFactory(factory).build();
        this.version = properties.graphApiVersion();
    }

    /**
     * Envia uma mensagem de modelo. Os parâmetros preenchem o corpo do modelo
     * ({{1}}, {{2}}...) na ordem.
     *
     * @return o ID da mensagem na Meta (wamid)
     */
    public String sendTemplate(String phoneNumberId, String token, String to, String templateName, String language,
                               List<String> bodyParameters) {
        List<Map<String, Object>> parameters = bodyParameters.stream()
                .map(p -> Map.<String, Object>of("type", "text", "text", p)).toList();
        Map<String, Object> template = new java.util.LinkedHashMap<>();
        template.put("name", templateName);
        template.put("language", Map.of("code", language));
        if (!parameters.isEmpty()) {
            template.put("components", List.of(Map.of("type", "body", "parameters", parameters)));
        }
        Map<String, Object> body = Map.of(
                "messaging_product", "whatsapp",
                "recipient_type", "individual",
                "to", to,
                "type", "template",
                "template", template);
        JsonNode response = call("POST", b -> b.path("/{version}/{id}/messages").build(version, phoneNumberId),
                token, body);
        JsonNode id = response.path("messages").path(0).path("id");
        if (!id.isString() || id.asString().isBlank()) {
            throw new MetaApiException(200, null, "Resposta da Meta sem o ID da mensagem");
        }
        return id.asString();
    }

    public PhoneNumberInfo phoneNumber(String phoneNumberId, String token) {
        JsonNode body = call("GET", b -> b.path("/{version}/{id}")
                .queryParam("fields", "display_phone_number,verified_name").build(version, phoneNumberId), token, null);
        return new PhoneNumberInfo(text(body, "display_phone_number"), text(body, "verified_name"));
    }

    /** IDs dos números da conta do WhatsApp Business (WABA). */
    public List<String> phoneNumberIds(String businessAccountId, String token) {
        List<String> ids = new ArrayList<>();
        paginate(businessAccountId, "phone_numbers", "id", token, item -> ids.add(text(item, "id")));
        return ids;
    }

    public List<TemplateInfo> templates(String businessAccountId, String token) {
        List<TemplateInfo> found = new ArrayList<>();
        paginate(businessAccountId, "message_templates", "name,language,status", token,
                item -> found.add(new TemplateInfo(text(item, "name"), text(item, "language"), text(item, "status"))));
        return found;
    }

    private void paginate(String businessAccountId, String edge, String fields, String token,
                          java.util.function.Consumer<JsonNode> each) {
        String after = null;
        for (int page = 0; page < MAX_PAGES; page++) {
            String cursor = after;
            JsonNode body = call("GET", b -> {
                UriBuilder builder = b.path("/{version}/{id}/{edge}").queryParam("fields", fields)
                        .queryParam("limit", 100);
                if (cursor != null) {
                    builder.queryParam("after", cursor);
                }
                return builder.build(version, businessAccountId, edge);
            }, token, null);
            body.path("data").forEach(each);
            JsonNode next = body.path("paging").path("next");
            String nextCursor = text(body.path("paging").path("cursors"), "after");
            if (next.isMissingNode() || next.isNull() || nextCursor == null) {
                return;
            }
            after = nextCursor;
        }
    }

    private JsonNode call(String method, Function<UriBuilder, java.net.URI> uri, String token, Object body) {
        Raw raw;
        try {
            RestClient.RequestBodySpec spec = rest.method(org.springframework.http.HttpMethod.valueOf(method))
                    .uri(uri)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                    .accept(MediaType.APPLICATION_JSON);
            if (body != null) {
                spec = spec.contentType(MediaType.APPLICATION_JSON).body(JSON.writeValueAsString(body));
            }
            raw = spec.exchange((request, response) -> new Raw(response.getStatusCode().value(),
                    parse(response.getBody().readAllBytes())), true);
        } catch (RestClientException e) {
            throw MetaApiException.network("Sem resposta da Meta (rede ou tempo esgotado)");
        }
        if (raw.status() >= 200 && raw.status() < 300) {
            return raw.body();
        }
        JsonNode error = raw.body().path("error");
        Integer code = error.path("code").isNumber() ? error.path("code").asInt() : null;
        String title = text(error, "error_user_title");
        if (title == null) {
            title = text(error, "message");
        }
        throw new MetaApiException(raw.status(), code, title);
    }

    private static JsonNode parse(byte[] bytes) throws IOException {
        if (bytes == null || bytes.length == 0) {
            return JSON.missingNode();
        }
        try {
            return JSON.readTree(bytes);
        } catch (RuntimeException e) {
            return JSON.missingNode();
        }
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isString() && !value.asString().isBlank() ? value.asString() : null;
    }
}
