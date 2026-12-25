package tech.kayys.numou.pos.application.port.out;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class CheckoutCapabilityPortContractTest {
    @Test
    void reservationReferenceIsNormalizedAndCannotBeBlank() {
        assertEquals("inventory-reservation-1",
                new CheckoutInventoryPort.Reservation(" inventory-reservation-1 ").reference());
        assertThrows(IllegalArgumentException.class, () -> new CheckoutInventoryPort.Reservation("  "));
    }

    @Test
    void paymentRequestRequiresStableIdentityAndPositiveAmount() {
        var request = new CheckoutPaymentPort.PaymentRequest(
                " tenant-1 ", " pos:checkout-1:payment ", " checkout-1 ",
                new BigDecimal("12.50"), "IDR", null);

        assertEquals("tenant-1", request.tenantId());
        assertEquals("pos:checkout-1:payment", request.idempotencyKey());
        assertEquals("checkout-1", request.checkoutReference());
        assertEquals("", request.description());

        assertThrows(IllegalArgumentException.class, () -> new CheckoutPaymentPort.PaymentRequest(
                "tenant-1", "key", "checkout-1", BigDecimal.ZERO, "IDR", "checkout"));
        assertThrows(IllegalArgumentException.class, () -> new CheckoutPaymentPort.PaymentRequest(
                "tenant-1", " ", "checkout-1", BigDecimal.ONE, "IDR", "checkout"));
    }

    @Test
    void paymentSnapshotRequiresStatusAndTenantScopedIdentity() {
        assertThrows(NullPointerException.class, () -> new CheckoutPaymentPort.PaymentSnapshot(
                "tenant-1", "payment-1", BigDecimal.ONE, "IDR", null));
        assertThrows(IllegalArgumentException.class, () -> new CheckoutPaymentPort.PaymentSnapshot(
                " ", "payment-1", BigDecimal.ONE, "IDR", CheckoutPaymentPort.Status.PENDING));
    }
}
