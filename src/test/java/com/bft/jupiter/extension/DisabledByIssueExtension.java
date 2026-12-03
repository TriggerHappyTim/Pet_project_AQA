package com.bft.jupiter.extension;

import com.bft.integration.jira.JiraIssueStatusClient;
import com.bft.jupiter.annotation.DisabledByIssue;
import org.junit.jupiter.api.extension.ConditionEvaluationResult;
import org.junit.jupiter.api.extension.ExecutionCondition;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Optional;

/**
 * JUnit 5 extension that disables tests based on linked Jira issue status.
 *
 * <p>Checks the issue status through Jira REST API. If the issue is still open,
 * the test is disabled. If the issue is closed/resolved, the test is enabled.
 *
 * <p>Configuration: {@code jira.url}/{@code JIRA_URL} and {@code jira.token}/{@code JIRA_TOKEN};
 * as a fallback {@code tms.url}/{@code TMS_URL} and {@code tms.token}/{@code TMS_TOKEN} are used.
 * If Jira is unavailable or not configured, the test stays disabled (conservative default).
 *
 * <p>Local bypass: {@code -DDISABLE_JIRA_CHECK=true} (or env {@code DISABLE_JIRA_CHECK=true})
 * enables all tests with {@code @DisabledByIssue} without calling Jira.
 */
public class DisabledByIssueExtension implements ExecutionCondition {

    private static final Logger log = LoggerFactory.getLogger(DisabledByIssueExtension.class);

    @Override
    public ConditionEvaluationResult evaluateExecutionCondition(ExtensionContext context) {
        DisabledByIssue annotation = context.getRequiredTestMethod()
                .getAnnotation(DisabledByIssue.class);

        if (annotation == null) {
            return ConditionEvaluationResult.enabled("No @DisabledByIssue annotation");
        }

        String issueKey = annotation.issueKey();
        String description = annotation.value();

        // Allow bypassing Jira check in local development
        boolean skipCheck = Boolean.parseBoolean(
                getPropertyOrEnv("DISABLE_JIRA_CHECK", "false"));

        if (skipCheck) {
            log.info("Jira check disabled via DISABLE_JIRA_CHECK. Test enabled: {} [{}]",
                    context.getRequiredTestMethod().getName(), issueKey);
            return ConditionEvaluationResult.enabled(
                    "Jira check disabled (DISABLE_JIRA_CHECK=true). Issue: " + issueKey);
        }

        Optional<Boolean> issueClosed = JiraIssueStatusClient.isClosed(issueKey);
        if (issueClosed.isPresent() && issueClosed.get()) {
            log.info("Test enabled: issue {} is closed [{}]",
                    issueKey, context.getRequiredTestMethod().getName());
            return ConditionEvaluationResult.enabled(
                    String.format("Issue %s is closed: %s", issueKey, description));
        }
        if (issueClosed.isPresent()) {
            log.warn("Test disabled by issue: {} - {} [{}]",
                    issueKey, description, context.getRequiredTestMethod().getName());
            return ConditionEvaluationResult.disabled(
                    String.format("Disabled by issue %s: %s", issueKey, description));
        }

        log.warn("Jira status for {} is unavailable; test stays disabled [{}]",
                issueKey, context.getRequiredTestMethod().getName());
        return ConditionEvaluationResult.disabled(
                String.format("Disabled by issue %s (Jira status unavailable): %s", issueKey, description));
    }

    private String getPropertyOrEnv(String name, String defaultValue) {
        String value = System.getProperty(name);
        if (value == null || value.isEmpty()) {
            value = System.getenv(name);
        }
        return value != null ? value : defaultValue;
    }
}
