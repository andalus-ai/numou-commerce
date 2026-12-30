package tech.kayys.numou.pos.application;

import org.junit.jupiter.api.Test;
import tech.kayys.numou.pos.application.CheckoutManualReviewResolutionService.*;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class CheckoutManualReviewResolutionServiceTest {
    private static final String TENANT = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa";
    private static final UUID CHECKOUT = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb");
    private static final Instant NOW = Instant.parse("2026-12-29T00:00:00Z");

    @Test void recordsDecisionUsingAuthenticatedActorAndStableRequestMetadata() {
        AtomicInteger authorizationCalls = new AtomicInteger();
        AtomicInteger writes = new AtomicInteger();
        ResolutionRequest[] captured = new ResolutionRequest[1];
        CheckoutManualReviewResolutionService service = new CheckoutManualReviewResolutionService(
                tenant -> {
                    authorizationCalls.incrementAndGet();
                    assertEquals(TENANT, tenant);
                    return "authenticated-operator-7";
                },
                request -> {
                    writes.incrementAndGet();
                    captured[0] = request;
                    return new ResolutionReceipt(UUID.randomUUID(), request.checkoutId(), request.tenantId(),
                            request.expectedCheckoutVersion(), request.idempotencyKey(), request.decision(),
                            request.requestedAt(), false);
                }, Clock.fixed(NOW, ZoneOffset.UTC));

        ResolveCommand command = new ResolveCommand(TENANT, CHECKOUT, 8, "resolve-001",
                "Payment provider reports success but inventory reservation expired",
                Decision.REQUEST_CROSS_CAPABILITY_RECONCILIATION);
        ResolutionReceipt receipt = service.resolve(command);

        assertEquals(1, authorizationCalls.get());
        assertEquals(1, writes.get());
        assertEquals("authenticated-operator-7", captured[0].actorId());
        assertEquals(8, captured[0].expectedCheckoutVersion());
        assertEquals(NOW, captured[0].requestedAt());
        assertEquals(Decision.REQUEST_CROSS_CAPABILITY_RECONCILIATION, receipt.decision());
        assertFalse(receipt.replayed());
    }

    @Test void deniesBeforePersistenceWhenHostAuthorizationFails() {
        AtomicInteger writes = new AtomicInteger();
        CheckoutManualReviewResolutionService service = new CheckoutManualReviewResolutionService(
                tenant -> { throw new SecurityException("forbidden"); },
                request -> { writes.incrementAndGet(); return null; },
                Clock.fixed(NOW, ZoneOffset.UTC));

        assertThrows(SecurityException.class, () -> service.resolve(command()));
        assertEquals(0, writes.get());
    }

    @Test void validatesReasonAndIdempotencyKeyBeforePersistence() {
        AtomicInteger writes = new AtomicInteger();
        CheckoutManualReviewResolutionService service = new CheckoutManualReviewResolutionService(
                tenant -> "operator-1",
                request -> { writes.incrementAndGet(); return null; },
                Clock.fixed(NOW, ZoneOffset.UTC));

        ResolveCommand invalid = new ResolveCommand(TENANT, CHECKOUT, 1, " ",
                "reason", Decision.ESCALATE_WITHOUT_AUTOMATED_ACTION);
        assertThrows(IllegalArgumentException.class, () -> service.resolve(invalid));
        assertEquals(0, writes.get());
    }

    private static ResolveCommand command() {
        return new ResolveCommand(TENANT, CHECKOUT, 3, "resolve-001", "operator investigation",
                Decision.ESCALATE_WITHOUT_AUTOMATED_ACTION);
    }
}
