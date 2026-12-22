package com.learning.booking;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("postgres")
@Import(PostgresTestConfiguration.class)
public class PostgresMigrationIT {
    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PostgreSQLContainer container;

    private record AppliedMigration(String version, boolean success) {}

    @Test
    void appliesExpectedMigrationsToContainerDatabase() {
        assertEquals(container.getDatabaseName(),
                jdbc.queryForObject("SELECT current_database()", String.class));

        var migrations = jdbc.query("""
        SELECT version, success
        FROM public.flyway_schema_history
        WHERE version IS NOT NULL
        ORDER BY installed_rank
        """, (rs, rowNum) -> new AppliedMigration(
                rs.getString("version"), rs.getBoolean("success")));

        assertEquals(List.of(new AppliedMigration("1", true),
                new AppliedMigration("3", true)), migrations);

        var tables = jdbc.queryForList("""
        SELECT table_name
        FROM information_schema.tables
        WHERE table_schema = 'public'
          AND table_type = 'BASE TABLE'
          AND table_name IN ('rooms', 'users', 'time_slots', 'bookings')
        ORDER BY table_name
        """, String.class);

        assertEquals(List.of("bookings", "rooms", "time_slots", "users"), tables);

        var versionColumnTypes = jdbc.queryForList("""
        SELECT data_type
        FROM information_schema.columns
        WHERE table_schema = 'public'
          AND table_name = 'bookings'
          AND column_name = 'version'
        """, String.class);

        assertEquals(List.of("bigint"), versionColumnTypes);

        String indexDefinition = jdbc.queryForObject("""
        SELECT indexdef
        FROM pg_indexes
        WHERE schemaname = 'public'
          AND tablename = 'bookings'
          AND indexname = 'bookings_one_active_per_slot_idx'
        """, String.class);

        assertNotNull(indexDefinition);
        String[] indexParts = indexDefinition.split(" WHERE ", 2);
        assertEquals(2, indexParts.length, indexDefinition);
        assertTrue(indexParts[0].startsWith("CREATE UNIQUE INDEX "), indexDefinition);
        assertTrue(indexParts[0].endsWith("(slot_id)"), indexDefinition);

        String predicate = indexParts[1].replace("::text", "")
                .replace("(", "").replace(")", "").trim();
        assertEquals("status = 'ACTIVE'", predicate, indexDefinition);
    }
}
