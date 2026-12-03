package com.bft.integration.jira;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Проверка классификации статусов Jira без обращения к сети.
 */
@Tag("regression")
class JiraIssueStatusClientTest {

    @Test
    void doneCategoryIsClosed() {
        assertTrue(JiraIssueStatusClient.isClosedStatus("done", "Любой статус"));
    }

    @Test
    void closedOrResolvedNameIsClosed() {
        assertTrue(JiraIssueStatusClient.isClosedStatus("indeterminate", "Closed"));
        assertTrue(JiraIssueStatusClient.isClosedStatus(null, "Решён"));
        assertTrue(JiraIssueStatusClient.isClosedStatus(null, "выполнено"));
    }

    @Test
    void openStatusIsNotClosed() {
        assertFalse(JiraIssueStatusClient.isClosedStatus("new", "Open"));
        assertFalse(JiraIssueStatusClient.isClosedStatus("indeterminate", "In Progress"));
        assertFalse(JiraIssueStatusClient.isClosedStatus(null, null));
    }
}
