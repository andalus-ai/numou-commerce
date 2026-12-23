package tech.kayys.numou.pos.adapter.persistence;

import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.Statement;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

@QuarkusTest
@QuarkusTestResource(PosPostgresTestResource.class)
class PostgresPosEventInboxTest {
    @Inject PostgresPosEventInbox inbox;
    @Inject DataSource dataSource;

    @BeforeEach
    void cleanInbox() throws Exception {
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement()) {
            statement.executeUpdate("DELETE FROM pos_consumer_inbox");
        }
    }

    @Test
    void sameTenantConsumerAndEventAreHandledOnlyOnce() {
        UUID tenant = UUID.randomUUID();
        UUID event = UUID.randomUUID();
        AtomicInteger effects = new AtomicInteger();

        assertTrue(inbox.executeOnce(tenant, "inventory-projection", event, effects::incrementAndGet));
        assertFalse(inbox.executeOnce(tenant, "inventory-projection", event, effects::incrementAndGet));

        assertEquals(1, effects.get());
        assertEquals(1, count(tenant, "inventory-projection", event));
    }

    @Test
    void differentConsumersAndTenantsHaveIndependentReceipts() {
        UUID tenantA = UUID.randomUUID();
        UUID tenantB = UUID.randomUUID();
        UUID event = UUID.randomUUID();
        AtomicInteger effects = new AtomicInteger();

        assertTrue(inbox.executeOnce(tenantA, "finance-ledger", event, effects::incrementAndGet));
        assertTrue(inbox.executeOnce(tenantA, "inventory-projection", event, effects::incrementAndGet));
        assertTrue(inbox.executeOnce(tenantB, "finance-ledger", event, effects::incrementAndGet));

        assertEquals(3, effects.get());
        assertEquals(1, count(tenantA, "finance-ledger", event));
        assertEquals(1, count(tenantA, "inventory-projection", event));
        assertEquals(1, count(tenantB, "finance-ledger", event));
    }

    @Test
    void handlerFailureRollsBackReceiptSoRedeliveryCanRetry() {
        UUID tenant = UUID.randomUUID();
        UUID event = UUID.randomUUID();
        AtomicInteger attempts = new AtomicInteger();

        assertThrows(IllegalStateException.class, () -> inbox.executeOnce(
                tenant, "finance-ledger", event, () -> {
                    attempts.incrementAndGet();
                    throw new IllegalStateException("temporary downstream failure");
                }));

        assertEquals(0, count(tenant, "finance-ledger", event));
        assertTrue(inbox.executeOnce(tenant, "finance-ledger", event, attempts::incrementAndGet));
        assertEquals(2, attempts.get());
        assertEquals(1, count(tenant, "finance-ledger", event));
    }

    @Test
    void rejectsBlankConsumerNameBeforeWritingReceipt() {
        UUID tenant = UUID.randomUUID();
        UUID event = UUID.randomUUID();

        assertThrows(IllegalArgumentException.class,
                () -> inbox.executeOnce(tenant, "  ", event, () -> fail("handler must not run")));
        assertEquals(0, countAll(tenant, event));
    }

    private int count(UUID tenant, String consumer, UUID event) {
        try (Connection connection = dataSource.getConnection();
             var statement = connection.prepareStatement("""
                     SELECT COUNT(*) FROM pos_consumer_inbox
                      WHERE tenant_id = ? AND consumer_name = ? AND event_id = ?
                     """)) {
            statement.setObject(1, tenant);
            statement.setString(2, consumer);
            statement.setObject(3, event);
            try (var rows = statement.executeQuery()) {
                rows.next();
                return rows.getInt(1);
            }
        } catch (Exception failure) {
            throw new AssertionError("Unable to count POS inbox receipts", failure);
        }
    }

    private int countAll(UUID tenant, UUID event) {
        try (Connection connection = dataSource.getConnection();
             var statement = connection.prepareStatement(
                     "SELECT COUNT(*) FROM pos_consumer_inbox WHERE tenant_id = ? AND event_id = ?")) {
            statement.setObject(1, tenant);
            statement.setObject(2, event);
            try (var rows = statement.executeQuery()) {
                rows.next();
                return rows.getInt(1);
            }
        } catch (Exception failure) {
            throw new AssertionError("Unable to count POS inbox receipts", failure);
        }
    }
}
