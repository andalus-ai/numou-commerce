package tech.kayys.numou.pos.application;

import tech.kayys.numou.pos.application.port.out.CheckoutRepository;
import tech.kayys.numou.pos.application.port.out.CheckoutRecoveryObserver;
import tech.kayys.numou.pos.domain.CheckoutSession;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Bounded tenant-scoped recovery entry point for a scheduler or operator workflow.
 * A short lease prevents multiple workers from selecting the same batch; expired
 * leases make abandoned work eligible again after a process crash.
 */
public final class CheckoutRecoveryService {
    private static final Duration DEFAULT_LEASE = Duration.ofMinutes(2);

    private final CheckoutRepository repository;
    private final CheckoutOrchestrationService orchestration;
    private final Clock clock;
    private final Duration leaseDuration;
    private final CheckoutRecoveryObserver observer;

    public CheckoutRecoveryService(CheckoutRepository repository, CheckoutOrchestrationService orchestration) {
        this(repository, orchestration, Clock.systemUTC(), DEFAULT_LEASE, CheckoutRecoveryObserver.NOOP);
    }

    public CheckoutRecoveryService(CheckoutRepository repository, CheckoutOrchestrationService orchestration,
            Clock clock, Duration leaseDuration) {
        this(repository, orchestration, clock, leaseDuration, CheckoutRecoveryObserver.NOOP);
    }

    public CheckoutRecoveryService(CheckoutRepository repository, CheckoutOrchestrationService orchestration,
            Clock clock, Duration leaseDuration, CheckoutRecoveryObserver observer) {
        this.repository = Objects.requireNonNull(repository);
        this.orchestration = Objects.requireNonNull(orchestration);
        this.clock = Objects.requireNonNull(clock);
        this.leaseDuration = Objects.requireNonNull(leaseDuration);
        this.observer = Objects.requireNonNull(observer);
        if (leaseDuration.isZero() || leaseDuration.isNegative())
            throw new IllegalArgumentException("leaseDuration must be positive");
    }

    public RecoveryReport recoverTenant(String tenantId, int limit) {
        if (tenantId == null || tenantId.isBlank()) throw new IllegalArgumentException("tenantId is required");
        if (limit < 1 || limit > 500) throw new IllegalArgumentException("limit must be between 1 and 500");

        String tenant = tenantId.trim();
        long startedNanos = System.nanoTime();
        Instant startedAt = clock.instant();
        UUID claimToken = UUID.randomUUID();
        var candidates = repository.claimRecoverable(tenant, claimToken, startedAt, startedAt.plus(leaseDuration), limit);
        int completed = 0, cancelled = 0, pending = 0, manualReviewRequired = 0, errors = 0;
        List<RecoveryFailure> failures = new ArrayList<>();
        try {
            for (CheckoutSession candidate : candidates) {
                try {
                    CheckoutSession result = orchestration.reconcile(tenant, candidate.id());
                    switch (result.status()) {
                        case COMPLETED -> completed++;
                        case CANCELLED -> cancelled++;
                        case MANUAL_REVIEW_REQUIRED -> manualReviewRequired++;
                        default -> pending++;
                    }
                } catch (RuntimeException failure) {
                    errors++;
                    failures.add(new RecoveryFailure(candidate.id(), failure.getClass().getSimpleName()));
                }
            }
            RecoveryReport report = new RecoveryReport(candidates.size(), completed, cancelled, pending,
                    manualReviewRequired, errors, failures);
            try {
                observer.recoveryCompleted(report, Duration.ofNanos(Math.max(0L, System.nanoTime() - startedNanos)));
            } catch (RuntimeException ignored) {
                // Telemetry must never change the outcome of a business recovery pass.
            }
            return report;
        } finally {
            // A crash leaves the lease to expire; normal completion releases it promptly.
            repository.releaseRecoveryClaims(tenant, claimToken);
        }
    }

    /** Returns an operator queue; these checkouts are intentionally not auto-reconciled. */
    public List<CheckoutSession> findManualReviewRequired(String tenantId, int limit) {
        if (tenantId == null || tenantId.isBlank()) throw new IllegalArgumentException("tenantId is required");
        if (limit < 1 || limit > 500) throw new IllegalArgumentException("limit must be between 1 and 500");
        return repository.findManualReviewRequired(tenantId.trim(), limit);
    }

    public record RecoveryFailure(UUID checkoutId, String failureType) {
        public RecoveryFailure {
            Objects.requireNonNull(checkoutId, "checkoutId");
            if (failureType == null || failureType.isBlank())
                throw new IllegalArgumentException("failureType is required");
        }
    }

    public record RecoveryReport(int attempted, int completed, int cancelled, int pending,
            int manualReviewRequired, int errors, List<RecoveryFailure> failures) {
        public RecoveryReport {
            failures = List.copyOf(Objects.requireNonNull(failures, "failures"));
            if (attempted < 0 || completed < 0 || cancelled < 0 || pending < 0
                    || manualReviewRequired < 0 || errors < 0)
                throw new IllegalArgumentException("recovery counts must not be negative");
            if (completed + cancelled + pending + manualReviewRequired + errors > attempted)
                throw new IllegalArgumentException("recovery outcomes cannot exceed attempted checkouts");
        }

        /** Retains source compatibility for callers using the report shape with failures. */
        public RecoveryReport(int attempted, int completed, int cancelled, int pending, int errors,
                List<RecoveryFailure> failures) {
            this(attempted, completed, cancelled, pending, 0, errors, failures);
        }

        /** Retains source compatibility for callers constructing the original report shape. */
        public RecoveryReport(int attempted, int completed, int cancelled, int pending, int errors) {
            this(attempted, completed, cancelled, pending, 0, errors, List.of());
        }
    }
}
