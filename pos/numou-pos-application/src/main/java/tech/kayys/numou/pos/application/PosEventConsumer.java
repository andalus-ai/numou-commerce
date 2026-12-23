package tech.kayys.numou.pos.application;

import tech.kayys.numou.pos.application.port.in.PosEventInbox;
import tech.kayys.numou.pos.application.port.out.PosOutboxEvent;

import java.util.Objects;

/** Shared entry point for idempotent handling of POS integration events. */
public final class PosEventConsumer {
    /** Must match pos_consumer_inbox.consumer_name VARCHAR(160). */
    public static final int MAX_CONSUMER_NAME_LENGTH = 160;

    private final PosEventInbox inbox;

    public PosEventConsumer(PosEventInbox inbox) {
        this.inbox = Objects.requireNonNull(inbox, "inbox cannot be null");
    }

    /**
     * Consumer names identify a logical subscription, not a process instance.
     * Use a stable name per business effect so independent consumers each run once.
     */
    public boolean consume(String consumerName, PosOutboxEvent event, Runnable handler) {
        Objects.requireNonNull(event, "event cannot be null");
        Objects.requireNonNull(handler, "handler cannot be null");
        if (consumerName == null || consumerName.isBlank()) {
            throw new IllegalArgumentException("consumerName cannot be blank");
        }
        String normalizedName = consumerName.trim();
        if (normalizedName.length() > MAX_CONSUMER_NAME_LENGTH) {
            throw new IllegalArgumentException(
                    "consumerName must not exceed " + MAX_CONSUMER_NAME_LENGTH + " characters");
        }
        return inbox.executeOnce(event.tenantId(), normalizedName, event.eventId(), handler);
    }
}
