package tech.kayys.numou.pos.application;

import tech.kayys.numou.pos.domain.CheckoutSession;

import java.time.Clock;
import java.util.Objects;
import java.util.UUID;

/**
 * Records an authorized operator decision for a checkout that automatic recovery
 * deliberately cannot resolve. This use case never changes payment or inventory
 * state and never changes the checkout's saga status.
 */
public final class CheckoutManualReviewResolutionService {
    private final AuthorizationPort authorization;
    private final ResolutionRepository resolutions;
    private final Clock clock;

    public CheckoutManualReviewResolutionService(AuthorizationPort authorization,
            ResolutionRepository resolutions, Clock clock) {
        this.authorization = Objects.requireNonNull(authorization);
        this.resolutions = Objects.requireNonNull(resolutions);
        this.clock = Objects.requireNonNull(clock);
    }

    public ResolutionReceipt resolve(ResolveCommand command) {
        Objects.requireNonNull(command, "command");
        String tenant = required(command.tenantId(), "tenantId");
        String actor = required(command.actorId(), "actorId");
        String reason = required(command.reason(), "reason");
        String key = required(command.idempotencyKey(), "idempotencyKey");
        Objects.requireNonNull(command.checkoutId(), "checkoutId");
        Objects.requireNonNull(command.decision(), "decision");
        if (command.expectedCheckoutVersion() < 0)
            throw new IllegalArgumentException("expectedCheckoutVersion cannot be negative");
        if (reason.length() > 1000) throw new IllegalArgumentException("reason exceeds 1000 characters");
        if (key.length() > 160) throw new IllegalArgumentException("idempotencyKey exceeds 160 characters");
        if (actor.length() > 200) throw new IllegalArgumentException("actorId exceeds 200 characters");

        // Authorization is evaluated against trusted host identity/context. The actor
        // field is an audit subject, not proof of identity by itself.
        authorization.requireCanResolve(tenant, actor);
        return resolutions.record(new ResolutionRequest(tenant, command.checkoutId(),
                command.expectedCheckoutVersion(), key, actor, reason, command.decision(),
                clock.instant()));
    }

    private static String required(String value, String field) {
        if (value == null || value.isBlank()) throw new IllegalArgumentException(field + " is required");
        return value.trim();
    }

    public enum Decision {
        REQUEST_FINANCE_RECONCILIATION,
        REQUEST_INVENTORY_RECONCILIATION,
        REQUEST_CROSS_CAPABILITY_RECONCILIATION,
        ESCALATE_WITHOUT_AUTOMATED_ACTION
    }

    public record ResolveCommand(String tenantId, UUID checkoutId, long expectedCheckoutVersion,
            String idempotencyKey, String actorId, String reason, Decision decision) { }

    public record ResolutionRequest(String tenantId, UUID checkoutId, long expectedCheckoutVersion,
            String idempotencyKey, String actorId, String reason, Decision decision, java.time.Instant requestedAt) { }

    public record ResolutionReceipt(UUID resolutionId, UUID checkoutId, String tenantId,
            long checkoutVersion, String idempotencyKey, Decision decision, java.time.Instant recordedAt,
            boolean replayed) { }

    @FunctionalInterface
    public interface AuthorizationPort {
        /** Must verify the authenticated host actor has POS_CHECKOUT_MANUAL_REVIEW_RESOLVE in tenant. */
        void requireCanResolve(String tenantId, String actorId);
    }

    @FunctionalInterface
    public interface ResolutionRepository {
        /**
         * Atomically verifies the checkout is still MANUAL_REVIEW_REQUIRED at the
         * expected version, appends the immutable decision and its outbox event,
         * and enforces tenant-scoped idempotency. Replays with different semantics
         * must fail rather than returning the earlier receipt.
         */
        ResolutionReceipt record(ResolutionRequest request);
    }
}
