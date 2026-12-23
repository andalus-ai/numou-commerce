package tech.kayys.numou.pos.application;

import org.junit.jupiter.api.Test;
import tech.kayys.numou.pos.application.port.in.PosEventInbox;
import tech.kayys.numou.pos.application.port.out.PosOutboxEvent;

import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class PosEventConsumerTest {
    @Test
    void runsHandlerOnlyOnceForSameConsumerAndEvent() {
        Set<String> processed = new HashSet<>();
        PosEventInbox inbox = (tenant, consumer, event, handler) -> {
            String key = tenant + ":" + consumer + ":" + event;
            if (!processed.add(key)) return false;
            handler.run();
            return true;
        };
        PosEventConsumer service = new PosEventConsumer(inbox);
        PosOutboxEvent event = event();
        AtomicInteger effects = new AtomicInteger();

        assertTrue(service.consume("inventory-projection", event, effects::incrementAndGet));
        assertFalse(service.consume("inventory-projection", event, effects::incrementAndGet));
        assertEquals(1, effects.get());
    }

    @Test
    void allowsIndependentConsumersToHandleSameEvent() {
        Set<String> processed = new HashSet<>();
        PosEventInbox inbox = (tenant, consumer, event, handler) -> {
            if (!processed.add(tenant + ":" + consumer + ":" + event)) return false;
            handler.run();
            return true;
        };
        PosEventConsumer service = new PosEventConsumer(inbox);
        PosOutboxEvent event = event();
        AtomicInteger effects = new AtomicInteger();

        assertTrue(service.consume("finance-ledger", event, effects::incrementAndGet));
        assertTrue(service.consume("inventory-projection", event, effects::incrementAndGet));
        assertEquals(2, effects.get());
    }

    @Test
    void trimsConsumerNameBeforePassingItToInbox() {
        AtomicReference<String> captured = new AtomicReference<>();
        PosEventInbox inbox = (tenant, consumer, event, handler) -> {
            captured.set(consumer);
            handler.run();
            return true;
        };

        new PosEventConsumer(inbox).consume("  inventory-projection  ", event(), () -> { });

        assertEquals("inventory-projection", captured.get());
    }

    @Test
    void rejectsConsumerNameLongerThanDatabaseColumnLimitBeforeCallingInbox() {
        AtomicInteger calls = new AtomicInteger();
        PosEventInbox inbox = (tenant, consumer, event, handler) -> {
            calls.incrementAndGet();
            return false;
        };
        String tooLong = "x".repeat(PosEventConsumer.MAX_CONSUMER_NAME_LENGTH + 1);

        assertThrows(IllegalArgumentException.class,
                () -> new PosEventConsumer(inbox).consume(tooLong, event(), () -> { }));
        assertEquals(0, calls.get());
    }

    @Test
    void rejectsBlankConsumerName() {
        assertThrows(IllegalArgumentException.class,
                () -> new PosEventConsumer((tenant, consumer, event, handler) -> false)
                        .consume("   ", event(), () -> { }));
    }

    @Test
    void handlerFailureIsPropagatedForRetry() {
        PosEventConsumer service = new PosEventConsumer((tenant, consumer, event, handler) -> {
            handler.run();
            return true;
        });
        assertThrows(IllegalStateException.class,
                () -> service.consume("finance-ledger", event(), () -> {
                    throw new IllegalStateException("temporary failure");
                }));
    }

    private static PosOutboxEvent event() {
        return new PosOutboxEvent(UUID.randomUUID(), UUID.randomUUID(), "Sale",
                UUID.randomUUID().toString(), "pos.sale.completed", 1,
                Instant.parse("2026-01-01T00:00:00Z"), "{}");
    }
}
