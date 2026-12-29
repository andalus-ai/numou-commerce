package tech.kayys.numou.pos.adapter.persistence;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.common.QuarkusTestResource;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tech.kayys.numou.foundation.domain.valueobject.Currency;
import tech.kayys.numou.foundation.domain.valueobject.Money;
import tech.kayys.numou.pos.application.CheckoutManualReviewResolutionService.Decision;
import tech.kayys.numou.pos.application.CheckoutManualReviewResolutionService.ResolutionRequest;
import tech.kayys.numou.pos.application.CheckoutManualReviewResolutionService.ResolutionReceipt;
import tech.kayys.numou.pos.domain.CheckoutSession;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@QuarkusTest
@QuarkusTestResource(PosPostgresTestResource.class)
class PostgresCheckoutManualReviewResolutionRepositoryTest {
    private static final String TENANT = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa";
    private static final Instant NOW = Instant.parse("2026-12-29T00:00:00Z");

    @Inject PostgresCheckoutManualReviewResolutionRepository resolutions;
    @Inject PostgresCheckoutRepository checkouts;
    @Inject DataSource dataSource;

    @BeforeEach void clean() throws Exception {
        try (Connection c = dataSource.getConnection(); Statement s = c.createStatement()) {
            s.executeUpdate("DELETE FROM pos_checkout_manual_review_resolution");
            s.executeUpdate("DELETE FROM pos_outbox_event WHERE event_type = 'PosCheckoutManualReviewResolutionRequested'");
            s.executeUpdate("DELETE FROM pos_checkout_session");
        }
    }

    @Test void appendsResolutionAndOutboxAtomicallyAndReturnsIdenticalReplay() throws Exception {
        CheckoutSession checkout = manualReviewCheckout();
        ResolutionRequest request = request(checkout, "resolution-key-1",
                Decision.REQUEST_CROSS_CAPABILITY_RECONCILIATION);

        ResolutionReceipt first = resolutions.record(request);
        ResolutionReceipt replay = resolutions.record(request);

        assertFalse(first.replayed());
        assertTrue(replay.replayed());
        assertEquals(first.resolutionId(), replay.resolutionId());
        assertEquals(1, count("pos_checkout_manual_review_resolution"));
        assertEquals(1, countOutbox());
        assertEquals(CheckoutSession.Status.MANUAL_REVIEW_REQUIRED,
                checkouts.find(TENANT, checkout.id()).orElseThrow().status());
    }

    @Test void rejectsIdempotencyKeyReuseWithDifferentDecision() {
        CheckoutSession checkout = manualReviewCheckout();
        resolutions.record(request(checkout, "resolution-key-2",
                Decision.REQUEST_FINANCE_RECONCILIATION));

        ResolutionRequest changed = request(checkout, "resolution-key-2",
                Decision.REQUEST_INVENTORY_RECONCILIATION);
        assertThrows(PostgresCheckoutManualReviewResolutionRepository.IdempotencyConflictException.class,
                () -> resolutions.record(changed));
        assertEquals(1, count("pos_checkout_manual_review_resolution"));
        assertEquals(1, countOutbox());
    }

    @Test void rejectsStaleCheckoutVersionAndDoesNotWriteResolutionOrEvent() throws Exception {
        CheckoutSession checkout = manualReviewCheckout();
        ResolutionRequest stale = new ResolutionRequest(TENANT, checkout.id(),
                checkout.version() - 1, "resolution-key-3", "operator-1", "investigated",
                Decision.ESCALATE_WITHOUT_AUTOMATED_ACTION, NOW.plusSeconds(10));

        assertThrows(PostgresCheckoutManualReviewResolutionRepository.StaleManualReviewResolutionException.class,
                () -> resolutions.record(stale));
        assertEquals(0, count("pos_checkout_manual_review_resolution"));
        assertEquals(0, countOutbox());
    }

    private CheckoutSession manualReviewCheckout() {
        UUID checkoutId = UUID.randomUUID();
        CheckoutSession started = CheckoutSession.start(checkoutId, TENANT, UUID.randomUUID(),
                Money.of(new BigDecimal("125.00"), Currency.of("IDR")), NOW);
        checkouts.create(started);
        CheckoutSession reserved = checkouts.update(started.reserveStock("reservation-" + checkoutId,
                NOW.plusSeconds(1)), 0);
        CheckoutSession payment = checkouts.update(reserved.attachPayment("payment-" + checkoutId,
                NOW.plusSeconds(2)), 1);
        CheckoutSession atRisk = checkouts.update(payment.markReservationAtRisk(NOW.plusSeconds(3)), 2);
        return checkouts.update(atRisk.requireManualReview(NOW.plusSeconds(4)), 3);
    }

    private static ResolutionRequest request(CheckoutSession checkout, String key, Decision decision) {
        return new ResolutionRequest(TENANT, checkout.id(), checkout.version(), key, "operator-1",
                "Payment and reservation state require human reconciliation", decision, NOW.plusSeconds(10));
    }

    private int count(String table) throws Exception {
        try (Connection c = dataSource.getConnection(); Statement s = c.createStatement();
             ResultSet rs = s.executeQuery("SELECT count(*) FROM " + table)) {
            rs.next();
            return rs.getInt(1);
        }
    }

    private int countOutbox() throws Exception {
        try (Connection c = dataSource.getConnection(); var ps = c.prepareStatement(
                "SELECT count(*) FROM pos_outbox_event WHERE event_type = ?")) {
            ps.setString(1, "PosCheckoutManualReviewResolutionRequested");
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }
}
