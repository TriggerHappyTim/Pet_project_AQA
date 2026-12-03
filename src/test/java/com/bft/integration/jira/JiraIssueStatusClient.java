package com.bft.integration.jira;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Проверяет статус Jira-задачи для {@code @DisabledByIssue}.
 *
 * <p>Использует Jira REST API: {@code GET /rest/api/2/issue/{key}?fields=status}.
 * URL и токен берутся из {@code jira.url}/{@code JIRA_URL} и {@code jira.token}/{@code JIRA_TOKEN};
 * если они не заданы — из {@code tms.url}/{@code TMS_URL} и {@code tms.token}/{@code TMS_TOKEN}
 * (TMS работает поверх Jira).
 *
 * <p>Если Jira недоступна или не настроена, возвращает {@link Optional#empty()}:
 * расширение обязано остаться консервативным и не включать тест без подтверждения.
 */
public final class JiraIssueStatusClient {

    private static final Logger log = LoggerFactory.getLogger(JiraIssueStatusClient.class);

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(5);
    private static final Set<String> CLOSED_STATUS_NAMES = Set.of(
            "closed", "resolved", "done", "закрыт", "закрыто", "решён", "решен", "выполнен", "выполнено");

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(CONNECT_TIMEOUT)
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    /** Кэш только подтверждённых ответов: unknown не кэшируем, чтобы пережить кратковременный сбой Jira. */
    private static final Map<String, Boolean> CACHE = new ConcurrentHashMap<>();

    private JiraIssueStatusClient() {
        throw new UnsupportedOperationException("This is a utility class and cannot be instantiated");
    }

    /**
     * Возвращает {@code true}, если задача закрыта/решена, {@code false} — если открыта,
     * и {@link Optional#empty()} — если статус получить не удалось.
     *
     * @param issueKey ключ задачи, например {@code EVS-1234}
     */
    public static Optional<Boolean> isClosed(String issueKey) {
        if (issueKey == null || issueKey.trim().isEmpty()) {
            return Optional.empty();
        }

        String key = issueKey.trim();
        Boolean cached = CACHE.get(key);
        if (cached != null) {
            return Optional.of(cached);
        }

        Optional<Boolean> result = fetchIsClosed(key);
        result.ifPresent(value -> CACHE.put(key, value));
        return result;
    }

    /**
     * Классификация статуса Jira. Вынесена отдельно, чтобы её можно было проверить без сети.
     *
     * @param categoryKey ключ категории статуса ({@code new}, {@code indeterminate}, {@code done})
     * @param statusName  отображаемое имя статуса
     * @return {@code true}, если задача считается закрытой
     */
    static boolean isClosedStatus(String categoryKey, String statusName) {
        if (categoryKey != null && "done".equalsIgnoreCase(categoryKey.trim())) {
            return true;
        }
        if (statusName == null) {
            return false;
        }
        return CLOSED_STATUS_NAMES.contains(statusName.trim().toLowerCase(Locale.ROOT));
    }

    private static Optional<Boolean> fetchIsClosed(String issueKey) {
        String baseUrl = resolve("jira.url", "JIRA_URL", "tms.url", "TMS_URL");
        String token = resolve("jira.token", "JIRA_TOKEN", "tms.token", "TMS_TOKEN");
        if (baseUrl == null || token == null) {
            log.debug("Jira status check skipped: jira.url/jira.token (or TMS_URL/TMS_TOKEN) not configured");
            return Optional.empty();
        }

        String url = trimTrailingSlash(baseUrl) + "/rest/api/2/issue/"
                + URLEncoder.encode(issueKey, StandardCharsets.UTF_8) + "?fields=status";
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(REQUEST_TIMEOUT)
                    .header("Accept", "application/json")
                    .header("Authorization", "Bearer " + token)
                    .GET()
                    .build();
            HttpResponse<String> response = HTTP.send(request,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));

            if (response.statusCode() != 200) {
                log.warn("Jira status check for '{}' returned HTTP {}", issueKey, response.statusCode());
                return Optional.empty();
            }
            return parseIsClosed(response.body());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("Jira status check for '{}' interrupted", issueKey);
            return Optional.empty();
        } catch (Exception e) {
            log.warn("Jira status check for '{}' failed: {}", issueKey, e.getMessage());
            return Optional.empty();
        }
    }

    private static Optional<Boolean> parseIsClosed(String body) {
        JsonObject root = JsonParser.parseString(body).getAsJsonObject();
        JsonObject status = root.getAsJsonObject("fields").getAsJsonObject("status");
        String name = status.has("name") ? status.get("name").getAsString() : null;
        String category = status.has("statusCategory") && status.getAsJsonObject("statusCategory").has("key")
                ? status.getAsJsonObject("statusCategory").get("key").getAsString()
                : null;
        return Optional.of(isClosedStatus(category, name));
    }

    private static String resolve(String sysProp, String envVar, String fallbackSysProp, String fallbackEnvVar) {
        String value = System.getProperty(sysProp);
        if (value == null || value.trim().isEmpty()) {
            value = System.getenv(envVar);
        }
        if (value == null || value.trim().isEmpty()) {
            value = System.getProperty(fallbackSysProp);
        }
        if (value == null || value.trim().isEmpty()) {
            value = System.getenv(fallbackEnvVar);
        }
        return value == null || value.trim().isEmpty() ? null : value.trim();
    }

    private static String trimTrailingSlash(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
