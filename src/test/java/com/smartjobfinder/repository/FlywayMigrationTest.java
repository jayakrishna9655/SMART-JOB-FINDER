package com.smartjobfinder.repository;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FlywayMigrationTest {

    @Test
    @DisplayName("Should apply all migrations in order")
    void testMigrationsRun() throws Exception {
        String url = "jdbc:h2:mem:migrations;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1";

        int applied = Flyway.configure()
                .dataSource(url, "sa", "")
                .locations("classpath:db/migration")
                .load()
                .migrate()
                .migrationsExecuted;

        assertEquals(10, applied);
        try (Connection connection = DriverManager.getConnection(url, "sa", "");
             ResultSet column = connection.getMetaData().getColumns(null, null, "scan_runs", "jobs_near_miss");
             ResultSet source = connection.getMetaData().getColumns(null, null, "job_postings", "description_source");
             ResultSet snippet = connection.getMetaData().getColumns(null, null, "job_postings", "email_snippet")) {
            assertTrue(column.next());
            assertTrue(source.next());
            assertTrue(snippet.next());
        }
    }

    private static int count(Connection connection, String sql) throws Exception {
        try (Statement statement = connection.createStatement(); ResultSet rows = statement.executeQuery(sql)) {
            rows.next();
            return rows.getInt(1);
        }
    }

    @Test
    @DisplayName("Upgrading a database from before V4 keeps every job and email record, and marks guessed dates")
    void testUpgradeKeepsOldRecords() throws Exception {
        String url = "jdbc:h2:mem:upgrade;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1";
        Flyway.configure().dataSource(url, "sa", "").locations("classpath:db/migration").target("3").load().migrate();

        try (Connection connection = DriverManager.getConnection(url, "sa", "");
             Statement statement = connection.createStatement()) {
            statement.execute("INSERT INTO job_postings (external_job_id, title, company, original_url, normalized_url, source, "
                    + "description_status, match_status, job_description, posted_at) VALUES "
                    + "('1', 'Java Developer', 'Acme', 'https://www.linkedin.com/jobs/view/1', 'https://www.linkedin.com/jobs/view/1', "
                    + "'LINKEDIN_EMAIL', 'PARTIAL', 'NEEDS_MANUAL_REVIEW', 'preview', '2026-10-30 10:00:00'), "
                    + "('2', 'Java Engineer', 'Acme', 'https://www.linkedin.com/jobs/view/2', 'https://www.linkedin.com/jobs/view/2', "
                    + "'LINKEDIN_EMAIL', 'COMPLETE', 'REJECTED', 'full text read earlier', '2026-10-30 10:00:00'), "
                    + "('3', 'Backend Developer', 'Globex', 'https://boards.greenhouse.io/globex/jobs/3', 'https://boards.greenhouse.io/globex/jobs/3', "
                    + "'GREENHOUSE', 'COMPLETE', 'QUALIFIED', 'full text', '2026-11-01 09:00:00')");
            statement.execute("INSERT INTO processed_emails (message_id, subject, jobs_extracted_count) VALUES ('msg-1', 'Alert', 2)");
        }

        Flyway.configure().dataSource(url, "sa", "").locations("classpath:db/migration").load().migrate();

        try (Connection connection = DriverManager.getConnection(url, "sa", "")) {
            assertEquals(3, count(connection, "SELECT COUNT(*) FROM job_postings"));
            assertEquals(1, count(connection, "SELECT COUNT(*) FROM processed_emails WHERE message_id = 'msg-1' AND status = 'PROCESSED'"));
            assertEquals(1, count(connection, "SELECT COUNT(*) FROM job_postings WHERE external_job_id = '1' "
                    + "AND description_status = 'PARTIAL_DESCRIPTION' AND posted_at_source = 'UNVERIFIED' AND job_description = 'preview'"));
            assertEquals(1, count(connection, "SELECT COUNT(*) FROM job_postings WHERE external_job_id = '2' "
                    + "AND description_status = 'DESCRIPTION_AVAILABLE' AND description_source = 'LINKEDIN_PAGE' AND job_description = 'full text read earlier'"));
            assertEquals(1, count(connection, "SELECT COUNT(*) FROM job_postings WHERE external_job_id = '3' "
                    + "AND description_source = 'GREENHOUSE' AND posted_at_source = 'GREENHOUSE' AND match_status = 'QUALIFIED'"));
        }
    }

    @Test
    @DisplayName("V5 gives back jobs that V4 rejected only for an old alert email, and keeps pasted descriptions")
    void testV5UndoesEmailAgeRejections() throws Exception {
        String url = "jdbc:h2:mem:v5;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1";
        Flyway.configure().dataSource(url, "sa", "").locations("classpath:db/migration").target("4").load().migrate();

        try (Connection connection = DriverManager.getConnection(url, "sa", "");
             Statement statement = connection.createStatement()) {
            statement.execute("INSERT INTO job_postings (external_job_id, title, company, original_url, normalized_url, source, "
                    + "description_status, match_status, match_explanation, job_description, description_source) VALUES "
                    + "('10', 'Java Developer', 'Acme', 'https://x/10', 'https://x/10', 'LINKEDIN_EMAIL', 'NEEDS_MANUAL_REVIEW', 'REJECTED', "
                    + "'NOT SCORED. Rejected because: The alert email for this job arrived 100 hours ago', NULL, NULL), "
                    + "('11', 'Java Developer', 'Acme', 'https://x/11', 'https://x/11', 'LINKEDIN_EMAIL', 'DESCRIPTION_AVAILABLE', 'QUALIFIED', "
                    + "'scored', 'pasted full description', 'MANUAL')");
        }

        Flyway.configure().dataSource(url, "sa", "").locations("classpath:db/migration").load().migrate();

        try (Connection connection = DriverManager.getConnection(url, "sa", "")) {
            assertEquals(1, count(connection, "SELECT COUNT(*) FROM job_postings WHERE external_job_id = '10' "
                    + "AND match_status = 'NEEDS_MANUAL_REVIEW' AND description_status = 'PENDING_ENRICHMENT'"));
            assertEquals(1, count(connection, "SELECT COUNT(*) FROM job_postings WHERE external_job_id = '11' "
                    + "AND job_description = 'pasted full description' AND description_source = 'MANUAL' AND match_status = 'QUALIFIED'"));
        }
    }
}
