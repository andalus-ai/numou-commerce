package tech.kayys.numou.pos.application;

import tech.kayys.numou.pos.application.port.out.CheckoutRepository;
import tech.kayys.numou.pos.domain.CheckoutSession;

import java.time.Clock;
import java.time.Duration;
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

    public CheckoutRecoveryService(CheckoutRepository repository, CheckoutOrchestrationService orchestration) {
        this(repository, orchestration, Clock.systemUTC(), DEFAULT_LEASE);
    }

    public CheckoutRecoveryService(CheckoutRepository repository, CheckoutOrchestrationService orchestration,
            Clock clock, Duration leaseDuration) {
        this.repository = Objects.requireNonNull(repository);
        this.orchestration = Objects.requireNonNull(orchestration);
        this.clock = Objects.requireNonNull(clock);
        this.leaseDuration = Objects.requireNonNull(leaseDuration);
        if (leaseDuration.isZero() || leaseDuration.isNegative())
            throw new IllegalArgumentException("leaseDuration must be positive");
    }

    public RecoveryReport recoverTenant(String tenantId, int limit) {
        if (tenantId == null || tenantId.isBlank()) throw new IllegalArgumentException("tenantId is required");
        if (limit < 1 || limit > 500) throw new IllegalArgumentException("limit must be between 1 and 500");

        String tenant = tenantId.trim();
        UUID claimToken = UUID.randomUUID();
        var now = clock.instant();
        var candidates = repository.claimRecoverable(tenant, claimToken, now, now.plus(leaseDuration), limit);
        int completed = 0, cancelled = 0, pending = 0, errors = 0;
        List<RecoveryFailure> failures = new ArrayList<>();
        try {
            for (CheckoutSession candidate : candidates) {
                try {
                    CheckoutSession result = orchestration.reconcile(tenant, candidate.id());
                    switch (result.status()) {
                        case COMPLETED -> completed++;
                        case CANCELLED -> cancelled++;
                        default -> pending++;
                    }
                } catch (RuntimeException failure) {
                    errors++;
                    failures.add(new RecoveryFailure(candidate.id(), failure.getClass().getSimpleName()));
                }
            }
            return new RecoveryReport(candidates.size(), completed, cancelled, pending, errors, failures);
        } finally {
            // A crash leaves the lease to expire; normal completion releases it promptly.
            repository.releaseRecoveryClaims(tenant, claimToken);
        }
    }

    /** Returns an operator queue; these checkouts are intentionally not auto-reconciled. */
    public java.util.List<CheckoutSession> findManualReviewRequired(String tenantId, int limit) {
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

    public record RecoveryReport(int attempted, int completed, int cancelled, int pending, int errors,
            List<RecoveryFailure> failures) {
        public RecoveryReport {
            failures = List.copyOf(Objects.requireNonNull(failures, "failures"));
            if (errors != failures.size())
                throw new IllegalArgumentException("errors must match the number of failure details");
        }

        /** Retains source compatibility for callers constructing the original report shape. */
        public RecoveryReport(int attempted, int completed, int cancelled, int pending, int errors) {
            this(attempted, completed, cancelled, pending, errors, List.of());
        }
    }
}
