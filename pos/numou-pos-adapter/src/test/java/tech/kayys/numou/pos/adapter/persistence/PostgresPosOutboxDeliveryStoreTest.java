package tech.kayys.numou.pos.adapter.persistence;

import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tech.kayys.numou.pos.application.port.out.PosOutboxDelivery;
import tech.kayys.numou.pos.application.port.out.PosOutboxEvent;
import tech.kayys.numou.pos.application.port.out.PosOutboxWriter;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@QuarkusTest
@QuarkusTestResource(PosPostgresTestResource.class)
class PostgresPosOutboxDeliveryStoreTest {
    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

    @Inject PostgresPosOutboxDeliveryStore deliveries;
    @Inject PosOutboxWriter writer;
    @Inject DataSource dataSource;

    @BeforeEach
    void cleanOutbox() throws Exception {
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement()) {
            statement.executeUpdate("DELETE FROM pos_outbox_replay_audit");
            statement.executeUpdate("DELETE FROM pos_outbox_event");
        }
    }

    @Test
    void claimsPendingEventAndRequiresMatchingLeaseTokenToComplete() {
        PosOutboxEvent event = event();
        writer.append(event);

        List<PosOutboxDelivery> claimed = deliveries.claimDue(NOW, NOW.plusSeconds(30), 10);

        assertEquals(1, claimed.size());
        PosOutboxDelivery delivery = claimed.getFirst();
        assertEquals(event.eventId(), delivery.event().eventId());
        assertEquals(1, delivery.attemptCount());
        assertNotNull(delivery.leaseToken());

        assertFalse(deliveries.markPublished(event.eventId(), UUID.randomUUID(), NOW.plusSeconds(1)),
                "a worker without the current lease token must not complete the event");
        assertTrue(deliveries.markPublished(event.eventId(), delivery.leaseToken(), NOW.plusSeconds(1)));
        assertTrue(deliveries.claimDue(NOW.plusSeconds(2), NOW.plusSeconds(32), 10).isEmpty());
        assertEquals("PUBLISHED", status(event.eventId()));
    }

    @Test
    void expiredLeaseCanBeReclaimedAndFencesThePreviousWorker() {
        PosOutboxEvent event = event();
        writer.append(event);

        PosOutboxDelivery first = deliveries.claimDue(NOW, NOW.plusSeconds(10), 10).getFirst();
        PosOutboxDelivery reclaimed = deliveries.claimDue(
                NOW.plusSeconds(11), NOW.plusSeconds(21), 10).getFirst();

        assertEquals(event.eventId(), reclaimed.event().eventId());
        assertEquals(2, reclaimed.attemptCount());
        assertNotEquals(first.leaseToken(), reclaimed.leaseToken());

        assertFalse(deliveries.markPublished(event.eventId(), first.leaseToken(), NOW.plusSeconds(12)),
                "the expired worker must not publish-complete a reclaimed row");
        assertFalse(deliveries.reschedule(event.eventId(), first.leaseToken(),
                NOW.plusSeconds(40), "stale worker failure", false),
                "the expired worker must not overwrite the new worker's retry state");
        assertEquals("IN_FLIGHT", status(event.eventId()));

        assertTrue(deliveries.markPublished(event.eventId(), reclaimed.leaseToken(), NOW.plusSeconds(13)));
        assertEquals("PUBLISHED", status(event.eventId()));
    }

    @Test
    void rescheduleReturnsEventToPendingAndItCanBeClaimedAgain() {
        PosOutboxEvent event = event();
        writer.append(event);

        PosOutboxDelivery first = deliveries.claimDue(NOW, NOW.plusSeconds(30), 10).getFirst();
        assertTrue(deliveries.reschedule(event.eventId(), first.leaseToken(),
                NOW.plusSeconds(60), "broker unavailable", false));
        assertTrue(deliveries.claimDue(NOW.plusSeconds(59), NOW.plusSeconds(89), 10).isEmpty());

        PosOutboxDelivery retry = deliveries.claimDue(
                NOW.plusSeconds(60), NOW.plusSeconds(90), 10).getFirst();
        assertEquals(event.eventId(), retry.event().eventId());
        assertEquals(2, retry.attemptCount());
        assertNotEquals(first.leaseToken(), retry.leaseToken());
    }

    @Test
    void deadLetterRescheduleCannotBeClaimedUntilExplicitReplay() {
        PosOutboxEvent event = event();
        writer.append(event);

        PosOutboxDelivery delivery = deliveries.claimDue(NOW, NOW.plusSeconds(30), 10).getFirst();
        assertTrue(deliveries.reschedule(event.eventId(), delivery.leaseToken(),
                NOW.plusSeconds(30), "permanent failure", true));
        assertEquals("DEAD", status(event.eventId()));
        assertTrue(deliveries.claimDue(NOW.plusSeconds(31), NOW.plusSeconds(61), 10).isEmpty());
    }

    private PosOutboxEvent event() {
        UUID tenant = UUID.randomUUID();
        UUID sale = UUID.randomUUID();
        return new PosOutboxEvent(UUID.randomUUID(), tenant, "Sale", sale.toString(),
                "pos.sale.completed", 1, NOW, "{\"saleId\":\"" + sale + "\"}");
    }

    private String status(UUID eventId) {
        try (Connection connection = dataSource.getConnection();
             var statement = connection.prepareStatement(
                     "SELECT delivery_status FROM pos_outbox_event WHERE event_id = ?")) {
            statement.setObject(1, eventId);
            try (var rows = statement.executeQuery()) {
                assertTrue(rows.next());
                return rows.getString(1);
            }
        } catch (Exception failure) {
            throw new AssertionError("Unable to read POS outbox status", failure);
        }
    }
}
