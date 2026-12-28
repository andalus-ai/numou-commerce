package tech.kayys.numou.pos.application;

import org.junit.jupiter.api.Test;
import tech.kayys.numou.foundation.domain.valueobject.Currency;
import tech.kayys.numou.foundation.domain.valueobject.Money;
import tech.kayys.numou.pos.application.port.out.*;
import tech.kayys.numou.pos.domain.*;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class CheckoutOrchestrationServiceTest {
    private static final String TENANT = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa";
    private static final UUID CHECKOUT = UUID.fromString("cccccccc-cccc-cccc-cccc-cccccccccccc");
    private static final UUID SALE_ID = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb");
    private static final Instant NOW = Instant.parse("2026-11-02T00:00:00Z");
    private final Money total = Money.of(new BigDecimal("125.00"), Currency.of("IDR"));

    private Sale openSale() {
        Sale sale = Sale.open(SALE_ID, UUID.fromString(TENANT),
                UUID.fromString("dddddddd-dddd-dddd-dddd-dddddddddddd"),
                UUID.fromString("eeeeeeee-eeee-eeee-eeee-eeeeeeeeeeee"),
                UUID.fromString("ffffffff-ffff-ffff-ffff-ffffffffffff"),
                SaleChannel.POS, "IDR", NOW.minusSeconds(60));
        return sale.addLine(new SaleLine(UUID.fromString("11111111-1111-1111-1111-111111111111"),
                "item-1", "Test item", "SKU-1", BigDecimal.ONE, "EA", total));
    }

    @Test void startIsIdempotentAcrossRetries() {
        Fixture f = new Fixture(CheckoutPaymentPort.Status.PENDING);
        CheckoutSession result = f.service.start(TENANT, CHECKOUT, SALE_ID);
        assertEquals(CheckoutSession.Status.PAYMENT_PENDING, result.status());
        assertEquals(total, result.amount());
        assertEquals("reservation-1", result.reservationReference());
        assertEquals("payment-1", result.paymentId());
        f.service.start(TENANT, CHECKOUT, SALE_ID);
        assertEquals(1, f.reserveCalls);
        assertEquals(1, f.createPaymentCalls);
        assertEquals(1, f.quoteCalls);
    }

    @Test void concurrentCreateWinnerIsReloadedInsteadOfCreatingDuplicateSideEffects() {
        Fixture f = new Fixture(CheckoutPaymentPort.Status.PENDING);
        f.raceCreateOnce = true;

        CheckoutSession result = f.service.start(TENANT, CHECKOUT, SALE_ID);

        assertEquals(CheckoutSession.Status.PAYMENT_PENDING, result.status());
        assertEquals(1, f.reserveCalls);
        assertEquals(1, f.createPaymentCalls);
        assertEquals(1, f.sessions.size());
    }

    @Test void committedReservationUpdateWithLostResponseIsReloadedBeforePaymentCreation() {
        Fixture f = new Fixture(CheckoutPaymentPort.Status.PENDING);
        f.commitThenThrowOnce = true;

        CheckoutSession result = f.service.start(TENANT, CHECKOUT, SALE_ID);

        assertEquals(CheckoutSession.Status.PAYMENT_PENDING, result.status());
        assertEquals(1, f.reserveCalls);
        assertEquals(1, f.createPaymentCalls);
        assertEquals(2, f.sessions.get(CHECKOUT).version());
    }

    @Test void retryKeepsAcceptedCheckoutPriceWhenSaleOrCurrentPricingChanges() {
        Fixture f = new Fixture(CheckoutPaymentPort.Status.PENDING);
        CheckoutSession first = f.service.start(TENANT, CHECKOUT, SALE_ID);

        // Simulate a later catalog/price-list change and even loss of the sale read model.
        f.quote = Money.of(new BigDecimal("999.00"), Currency.of("IDR"));
        f.sale = null;

        CheckoutSession retried = f.service.start(TENANT, CHECKOUT, SALE_ID);

        assertEquals(first.amount(), retried.amount());
        assertEquals(total, retried.amount());
        assertEquals(1, f.quoteCalls, "an existing checkout must not be repriced");
        assertEquals(1, f.reserveCalls);
        assertEquals(1, f.createPaymentCalls);
    }

    @Test void checkoutRejectsMissingOrNonOpenSaleBeforeReservingStock() {
        Fixture missing = new Fixture(CheckoutPaymentPort.Status.PENDING);
        missing.sale = null;
        assertThrows(IllegalArgumentException.class, () -> missing.service.start(TENANT, CHECKOUT, SALE_ID));
        assertEquals(0, missing.reserveCalls);

        Fixture completed = new Fixture(CheckoutPaymentPort.Status.PENDING);
        completed.sale = completed.sale.complete(NOW);
        assertThrows(IllegalStateException.class, () -> completed.service.start(TENANT, CHECKOUT, SALE_ID));
        assertEquals(0, completed.reserveCalls);
    }

    @Test void checkoutRejectsQuoteCurrencyMismatchBeforeReservingStock() {
        Fixture f = new Fixture(CheckoutPaymentPort.Status.PENDING);
        f.quote = Money.of(new BigDecimal("125.00"), Currency.of("USD"));
        assertThrows(IllegalStateException.class, () -> f.service.start(TENANT, CHECKOUT, SALE_ID));
        assertEquals(0, f.reserveCalls);
    }

    @Test void stockIsCommittedOnlyAfterPaymentSuccess() {
        Fixture f = new Fixture(CheckoutPaymentPort.Status.PENDING);
        f.service.start(TENANT, CHECKOUT, SALE_ID);
        assertEquals(CheckoutSession.Status.PAYMENT_PENDING, f.service.reconcile(TENANT, CHECKOUT).status());
        assertEquals(0, f.commitCalls);
        f.paymentStatus = CheckoutPaymentPort.Status.SUCCEEDED;
        assertEquals(CheckoutSession.Status.COMPLETED, f.service.reconcile(TENANT, CHECKOUT).status());
        assertEquals(1, f.commitCalls);
    }

    @Test void paidCheckoutRetriesInventoryFinalizationAfterCompensationIsRequired() {
        Fixture f = new Fixture(CheckoutPaymentPort.Status.SUCCEEDED);
        f.service.start(TENANT, CHECKOUT, SALE_ID);
        f.failNextCommit = true;

        assertThrows(IllegalStateException.class, () -> f.service.reconcile(TENANT, CHECKOUT));
        CheckoutSession pending = f.sessions.get(CHECKOUT);
        assertEquals(CheckoutSession.Status.COMPENSATION_REQUIRED, pending.status());
        assertEquals(4, pending.version());

        CheckoutSession completed = f.service.reconcile(TENANT, CHECKOUT);
        assertEquals(CheckoutSession.Status.COMPLETED, completed.status());
        assertEquals(2, f.commitCalls);
    }

    @Test void unknownPaymentDoesNotReleaseOrCommitStock() {
        Fixture f = new Fixture(CheckoutPaymentPort.Status.UNKNOWN);
        f.service.start(TENANT, CHECKOUT, SALE_ID);
        assertEquals(CheckoutSession.Status.PAYMENT_UNKNOWN, f.service.reconcile(TENANT, CHECKOUT).status());
        assertEquals(0, f.releaseCalls);
        assertEquals(0, f.commitCalls);
    }

    @Test void failedPaymentReleasesReservation() {
        Fixture f = new Fixture(CheckoutPaymentPort.Status.FAILED);
        f.service.start(TENANT, CHECKOUT, SALE_ID);
        assertEquals(CheckoutSession.Status.CANCELLED, f.service.reconcile(TENANT, CHECKOUT).status());
        assertEquals(1, f.releaseCalls);
    }

    @Test void pendingPaymentWithExpiredReservationIsMarkedAtRiskWithoutReleasingStock() {
        Fixture f = new Fixture(CheckoutPaymentPort.Status.PENDING);
        f.service.start(TENANT, CHECKOUT, SALE_ID);
        f.reservationStatus = CheckoutInventoryPort.ReservationStatus.EXPIRED;
        CheckoutSession result = f.service.reconcile(TENANT, CHECKOUT);
        assertEquals(CheckoutSession.Status.RESERVATION_AT_RISK, result.status());
        assertEquals(0, f.releaseCalls);
        assertEquals(0, f.commitCalls);
    }

    @Test void successfulPaymentAfterReservationExpiryEscalatesFromAtRiskToManualReview() {
        Fixture f = new Fixture(CheckoutPaymentPort.Status.PENDING);
        f.service.start(TENANT, CHECKOUT, SALE_ID);
        f.reservationStatus = CheckoutInventoryPort.ReservationStatus.EXPIRED;
        assertEquals(CheckoutSession.Status.RESERVATION_AT_RISK,
                f.service.reconcile(TENANT, CHECKOUT).status());

        f.paymentStatus = CheckoutPaymentPort.Status.SUCCEEDED;
        CheckoutSession result = f.service.reconcile(TENANT, CHECKOUT);
        assertEquals(CheckoutSession.Status.MANUAL_REVIEW_REQUIRED, result.status());
        assertEquals(0, f.commitCalls);
        assertEquals(0, f.releaseCalls);
        assertEquals(result, f.service.reconcile(TENANT, CHECKOUT));
    }

    @Test void successfulPaymentWithAlreadyCommittedReservationCompletesWithoutSecondCommit() {
        Fixture f = new Fixture(CheckoutPaymentPort.Status.SUCCEEDED);
        f.service.start(TENANT, CHECKOUT, SALE_ID);
        f.reservationStatus = CheckoutInventoryPort.ReservationStatus.COMMITTED;
        CheckoutSession result = f.service.reconcile(TENANT, CHECKOUT);
        assertEquals(CheckoutSession.Status.COMPLETED, result.status());
        assertEquals(0, f.commitCalls);
    }

    @Test void failedPaymentAfterReservationExpiryCancelsWithoutRedundantRelease() {
        Fixture f = new Fixture(CheckoutPaymentPort.Status.PENDING);
        f.service.start(TENANT, CHECKOUT, SALE_ID);
        f.reservationStatus = CheckoutInventoryPort.ReservationStatus.EXPIRED;
        assertEquals(CheckoutSession.Status.RESERVATION_AT_RISK,
                f.service.reconcile(TENANT, CHECKOUT).status());

        f.paymentStatus = CheckoutPaymentPort.Status.FAILED;
        CheckoutSession result = f.service.reconcile(TENANT, CHECKOUT);
        assertEquals(CheckoutSession.Status.CANCELLED, result.status());
        assertEquals(0, f.releaseCalls);
    }

    @Test void manualReviewCheckoutIsVisibleInOperatorQueueAndNotAutomaticallyRetried() {
        Fixture f = new Fixture(CheckoutPaymentPort.Status.SUCCEEDED);
        f.service.start(TENANT, CHECKOUT, SALE_ID);
        f.reservationStatus = CheckoutInventoryPort.ReservationStatus.EXPIRED;
        f.service.reconcile(TENANT, CHECKOUT);

        CheckoutRecoveryService worker = new CheckoutRecoveryService(f.repository, f.service);
        assertEquals(1, worker.findManualReviewRequired(TENANT, 10).size());
        assertEquals(0, worker.recoverTenant(TENANT, 10).attempted());
    }

    @Test void unresolvedPaymentWithCommittedReservationRequiresManualReview() {
        Fixture f = new Fixture(CheckoutPaymentPort.Status.PENDING);
        f.service.start(TENANT, CHECKOUT, SALE_ID);
        f.reservationStatus = CheckoutInventoryPort.ReservationStatus.COMMITTED;
        CheckoutSession result = f.service.reconcile(TENANT, CHECKOUT);
        assertEquals(CheckoutSession.Status.MANUAL_REVIEW_REQUIRED, result.status());
        assertEquals(0, f.releaseCalls);
        assertEquals(0, f.commitCalls);
    }

    @Test void recoveryWorkerProcessesOnlyTenantScopedBoundedCandidates() {
        Fixture f = new Fixture(CheckoutPaymentPort.Status.SUCCEEDED);
        f.service.start(TENANT, CHECKOUT, SALE_ID);
        CheckoutRecoveryService worker = new CheckoutRecoveryService(f.repository, f.service);
        CheckoutRecoveryService.RecoveryReport report = worker.recoverTenant(TENANT, 10);
        assertEquals(1, report.attempted());
        assertEquals(1, report.completed());
        assertEquals(0, report.errors());
    }

    @Test void recoveryReportIdentifiesFailedCheckoutWithoutLeakingExceptionMessages() {
        Fixture f = new Fixture(CheckoutPaymentPort.Status.SUCCEEDED);
        f.service.start(TENANT, CHECKOUT, SALE_ID);
        f.failNextCommit = true;

        CheckoutRecoveryService worker = new CheckoutRecoveryService(f.repository, f.service,
                Clock.fixed(NOW, ZoneOffset.UTC), java.time.Duration.ofSeconds(60));
        CheckoutRecoveryService.RecoveryReport report = worker.recoverTenant(TENANT, 10);

        assertEquals(1, report.attempted());
        assertEquals(1, report.errors());
        assertEquals(1, report.failures().size());
        assertEquals(CHECKOUT, report.failures().get(0).checkoutId());
        assertEquals("IllegalStateException", report.failures().get(0).failureType());
        assertEquals(CheckoutSession.Status.COMPENSATION_REQUIRED, f.sessions.get(CHECKOUT).status());
    }

    @Test void recoveryObserverReceivesAggregateReportAndCannotBreakRecovery() {
        Fixture f = new Fixture(CheckoutPaymentPort.Status.SUCCEEDED);
        f.service.start(TENANT, CHECKOUT, SALE_ID);
        List<CheckoutRecoveryService.RecoveryReport> observed = new ArrayList<>();
        CheckoutRecoveryService worker = new CheckoutRecoveryService(f.repository, f.service,
                Clock.fixed(NOW, ZoneOffset.UTC), java.time.Duration.ofSeconds(60),
                (report, duration) -> {
                    observed.add(report);
                    assertEquals(java.time.Duration.ZERO, duration);
                    throw new IllegalStateException("metrics backend unavailable");
                });

        CheckoutRecoveryService.RecoveryReport report = worker.recoverTenant(TENANT, 10);

        assertEquals(1, report.completed());
        assertEquals(1, observed.size());
        assertSame(report, observed.get(0));
    }

    @Test void recoveryWorkerSkipsAnAlreadyClaimedCheckoutAndRetriesAfterLeaseRelease() {
        Fixture f = new Fixture(CheckoutPaymentPort.Status.SUCCEEDED);
        f.service.start(TENANT, CHECKOUT, SALE_ID);
        UUID firstWorker = UUID.randomUUID();
        f.repository.claimRecoverable(TENANT, firstWorker, NOW, NOW.plusSeconds(60), 10);

        CheckoutRecoveryService worker = new CheckoutRecoveryService(f.repository, f.service,
                Clock.fixed(NOW, ZoneOffset.UTC), java.time.Duration.ofSeconds(60));
        CheckoutRecoveryService.RecoveryReport skipped = worker.recoverTenant(TENANT, 10);
        assertEquals(0, skipped.attempted());
        assertEquals(0, f.commitCalls);

        f.repository.releaseRecoveryClaims(TENANT, firstWorker);
        CheckoutRecoveryService.RecoveryReport recovered = worker.recoverTenant(TENANT, 10);
        assertEquals(1, recovered.attempted());
        assertEquals(1, recovered.completed());
        assertEquals(1, f.commitCalls);
    }

    private final class Fixture {
        final Map<UUID, CheckoutSession> sessions = new HashMap<>();
        final Map<UUID, RecoveryClaim> claims = new HashMap<>();
        final CheckoutRepository repository;
        record RecoveryClaim(UUID token, Instant until) {}
        int reserveCalls, commitCalls, releaseCalls, createPaymentCalls, quoteCalls;
        boolean failNextCommit;
        boolean raceCreateOnce;
        boolean commitThenThrowOnce;
        CheckoutPaymentPort.Status paymentStatus;
        CheckoutInventoryPort.ReservationStatus reservationStatus = CheckoutInventoryPort.ReservationStatus.ACTIVE;
        Sale sale = openSale();
        Money quote = total;
        final CheckoutOrchestrationService service;

        Fixture(CheckoutPaymentPort.Status status) {
            paymentStatus = status;
            repository = new CheckoutRepository() {
                public Optional<CheckoutSession> find(String tenant, UUID id) {
                    return Optional.ofNullable(sessions.get(id)).filter(s -> s.tenantId().equals(tenant));
                }
                public List<CheckoutSession> claimRecoverable(String tenant, UUID token, Instant now,
                        Instant leaseUntil, int limit) {
                    return sessions.values().stream().filter(s -> s.tenantId().equals(tenant))
                            .filter(s -> s.status() == CheckoutSession.Status.PAYMENT_PENDING
                                    || s.status() == CheckoutSession.Status.PAYMENT_UNKNOWN
                                    || s.status() == CheckoutSession.Status.PAID
                                    || s.status() == CheckoutSession.Status.COMPENSATION_REQUIRED
                                    || s.status() == CheckoutSession.Status.RESERVATION_AT_RISK)
                            .filter(s -> !claims.containsKey(s.id()) || !claims.get(s.id()).until().isAfter(now))
                            .limit(limit).peek(s -> claims.put(s.id(), new RecoveryClaim(token, leaseUntil))).toList();
                }
                public List<CheckoutSession> findManualReviewRequired(String tenant, int limit) {
                    return sessions.values().stream().filter(s -> s.tenantId().equals(tenant))
                            .filter(s -> s.status() == CheckoutSession.Status.MANUAL_REVIEW_REQUIRED)
                            .limit(limit).toList();
                }
                public void releaseRecoveryClaims(String tenant, UUID token) {
                    claims.entrySet().removeIf(entry -> entry.getValue().token().equals(token)
                            && sessions.get(entry.getKey()).tenantId().equals(tenant));
                }
                public CheckoutSession create(CheckoutSession s) {
                    if (sessions.putIfAbsent(s.id(), s) != null) throw new IllegalStateException("duplicate");
                    if (raceCreateOnce) {
                        raceCreateOnce = false;
                        throw new IllegalStateException("concurrent request committed the unique checkout first");
                    }
                    return s;
                }
                public CheckoutSession update(CheckoutSession s, long expected) {
                    CheckoutSession old = sessions.get(s.id());
                    if (old == null || !old.tenantId().equals(s.tenantId()) || old.version() != expected)
                        throw new IllegalStateException("version conflict");
                    sessions.put(s.id(), s);
                    if (commitThenThrowOnce) {
                        commitThenThrowOnce = false;
                        throw new IllegalStateException("checkout update committed but response was lost");
                    }
                    return s;
                }
            };
            CheckoutSalePort salePort = (tenant, id) -> Optional.ofNullable(sale)
                    .filter(value -> value.id().equals(id) && value.tenantId().toString().equals(tenant));
            CheckoutPricingPort pricingPort = (tenant, persistedSale) -> {
                quoteCalls++;
                return quote;
            };
            CheckoutInventoryPort stock = new CheckoutInventoryPort() {
                public Reservation reserve(String tenant, UUID checkout, UUID saleId, String key) {
                    reserveCalls++; return new Reservation("reservation-1");
                }
                public ReservationSnapshot inspect(String tenant, String ref) { return new ReservationSnapshot(reservationStatus); }
                public void commit(String tenant, String ref, String key) {
                    commitCalls++;
                    if (failNextCommit) {
                        failNextCommit = false;
                        throw new IllegalStateException("inventory commit temporarily unavailable");
                    }
                }
                public void release(String tenant, String ref, String key) { releaseCalls++; }
            };
            CheckoutPaymentPort payment = new CheckoutPaymentPort() {
                public PaymentSnapshot createOrGet(PaymentRequest request) {
                    createPaymentCalls++;
                    return snapshot(request.tenantId(), "payment-1", request.amount(), request.currency());
                }
                public Optional<PaymentSnapshot> find(String tenant, String id) {
                    return Optional.of(snapshot(tenant, id, total.amount(), total.currency().code()));
                }
                private PaymentSnapshot snapshot(String tenant, String id, BigDecimal amount, String currency) {
                    return new PaymentSnapshot(tenant, id, amount, currency, paymentStatus);
                }
            };
            service = new CheckoutOrchestrationService(repository, salePort, pricingPort, stock, payment,
                    Clock.fixed(NOW, ZoneOffset.UTC));
        }
    }
}
