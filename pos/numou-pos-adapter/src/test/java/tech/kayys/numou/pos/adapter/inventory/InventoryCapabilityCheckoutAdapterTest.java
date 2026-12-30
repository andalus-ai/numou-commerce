package tech.kayys.numou.pos.adapter.inventory;

import org.junit.jupiter.api.Test;
import tech.kayys.numou.pos.application.port.out.CheckoutInventoryPort;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class InventoryCapabilityCheckoutAdapterTest {
    private static final String TENANT = "tenant-a";
    private static final UUID CHECKOUT = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");
    private static final UUID OTHER_CHECKOUT = UUID.fromString("eeeeeeee-eeee-eeee-eeee-eeeeeeeeeeee");
    private static final UUID SALE = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb");
    private static final UUID OTHER_SALE = UUID.fromString("dddddddd-dddd-dddd-dddd-dddddddddddd");
    private static final UUID LINE = UUID.fromString("cccccccc-cccc-cccc-cccc-cccccccccccc");

    @Test
    void reserveResolvesCheckoutSnapshotAndPassesStableIdempotencyKey() {
        var demand = line();
        final InventoryCheckoutClient.ReserveSaleRequest[] captured = new InventoryCheckoutClient.ReserveSaleRequest[1];
        InventoryCheckoutClient client = new FakeClient() {
            @Override public ReservationReceipt reserve(ReserveSaleRequest request) {
                captured[0] = request;
                return receipt(TENANT, CHECKOUT, SALE);
            }
        };
        CheckoutInventoryPort adapter = adapter((tenant, checkout, sale) -> {
            assertEquals(TENANT, tenant);
            assertEquals(CHECKOUT, checkout);
            assertEquals(SALE, sale);
            return List.of(demand);
        }, client);

        var result = adapter.reserve(TENANT, CHECKOUT, SALE, "pos:" + CHECKOUT + ":reserve");

        assertEquals("reservation-aggregate-1", result.reference());
        assertEquals("pos:" + CHECKOUT + ":reserve", captured[0].idempotencyKey());
        assertEquals(demand, captured[0].lines().get(0));
    }

    @Test
    void reserveRejectsEmptyDemandBeforeCallingInventory() {
        final boolean[] called = {false};
        InventoryCheckoutClient client = new FakeClient() {
            @Override public ReservationReceipt reserve(ReserveSaleRequest request) {
                called[0] = true;
                return receipt(TENANT, CHECKOUT, SALE);
            }
        };
        assertThrows(IllegalStateException.class,
                () -> adapter((tenant, checkout, sale) -> List.of(), client)
                        .reserve(TENANT, CHECKOUT, SALE, "stable-key"));
        assertFalse(called[0]);
    }

    @Test
    void reserveRejectsReceiptFromAnotherTenantCheckoutOrSale() {
        InventoryCheckoutClient client = new FakeClient() {
            @Override public ReservationReceipt reserve(ReserveSaleRequest request) {
                return receipt(TENANT, CHECKOUT, OTHER_SALE);
            }
        };
        assertThrows(IllegalStateException.class,
                () -> adapter((tenant, checkout, sale) -> List.of(line()), client)
                        .reserve(TENANT, CHECKOUT, SALE, "stable-key"));
    }

    @Test
    void inspectReturnsAuthoritativeReservationState() {
        InventoryCheckoutClient client = new FakeClient() {
            @Override public ReservationStatusSnapshot inspect(String tenant, String reference) {
                assertEquals(TENANT, tenant);
                assertEquals("reservation-aggregate-1", reference);
                return new ReservationStatusSnapshot(ReservationStatus.EXPIRED);
            }
        };
        CheckoutInventoryPort adapter = adapter((tenant, checkout, sale) -> List.of(), client);
        assertEquals(CheckoutInventoryPort.ReservationStatus.EXPIRED,
                adapter.inspect(TENANT, "reservation-aggregate-1").status());
    }

    @Test
    void commitAndReleaseForwardTheOriginalStableKeys() {
        final String[] calls = new String[2];
        InventoryCheckoutClient client = new FakeClient() {
            @Override public void commit(String tenant, String ref, String key) {
                calls[0] = tenant + "|" + ref + "|" + key;
            }
            @Override public void release(String tenant, String ref, String key) {
                calls[1] = tenant + "|" + ref + "|" + key;
            }
        };
        CheckoutInventoryPort adapter = adapter((tenant, checkout, sale) -> List.of(), client);
        adapter.commit(TENANT, "reservation-1", "pos:checkout:commit-stock");
        adapter.release(TENANT, "reservation-1", "pos:checkout:release-stock");
        assertEquals("tenant-a|reservation-1|pos:checkout:commit-stock", calls[0]);
        assertEquals("tenant-a|reservation-1|pos:checkout:release-stock", calls[1]);
    }

    @Test
    void ambiguousReserveRetryUsesTheSameCheckoutSnapshotAndDemand() {
        final int[] attempts = {0};
        final String[] keys = new String[2];
        final List<CheckoutInventoryDemandResolver.ReservationLine>[] demands = new List[2];
        final UUID[] checkoutIds = new UUID[2];
        InventoryCheckoutClient client = new FakeClient() {
            @Override public ReservationReceipt reserve(ReserveSaleRequest request) {
                keys[attempts[0]] = request.idempotencyKey();
                demands[attempts[0]] = request.lines();
                checkoutIds[attempts[0]] = request.checkoutId();
                attempts[0]++;
                if (attempts[0] == 1) throw new IllegalStateException("response lost after Inventory commit");
                return receipt(TENANT, CHECKOUT, SALE);
            }
        };
        CheckoutInventoryPort adapter = adapter((tenant, checkout, sale) -> {
            assertEquals(CHECKOUT, checkout);
            return List.of(line());
        }, client);

        assertThrows(IllegalStateException.class,
                () -> adapter.reserve(TENANT, CHECKOUT, SALE, "pos:" + CHECKOUT + ":reserve"));
        var recovered = adapter.reserve(TENANT, CHECKOUT, SALE, "pos:" + CHECKOUT + ":reserve");

        assertEquals("reservation-aggregate-1", recovered.reference());
        assertEquals(2, attempts[0]);
        assertEquals(keys[0], keys[1]);
        assertEquals("pos:" + CHECKOUT + ":reserve", keys[0]);
        assertEquals(CHECKOUT, checkoutIds[0]);
        assertEquals(checkoutIds[0], checkoutIds[1]);
        assertEquals(demands[0], demands[1]);
    }

    @Test
    void differentCheckoutIdsResolveDifferentSnapshots() {
        final UUID[] resolved = new UUID[1];
        CheckoutInventoryDemandResolver resolver = (tenant, checkout, sale) -> {
            resolved[0] = checkout;
            return List.of(line());
        };
        InventoryCheckoutClient client = new FakeClient();
        CheckoutInventoryPort adapter = adapter(resolver, client);

        adapter.reserve(TENANT, OTHER_CHECKOUT, SALE, "other-checkout-reserve");

        assertEquals(OTHER_CHECKOUT, resolved[0]);
    }

    private static CheckoutInventoryPort adapter(CheckoutInventoryDemandResolver resolver,
                                                  InventoryCheckoutClient client) {
        return new InventoryCapabilityCheckoutAdapter(resolver, client);
    }

    private static CheckoutInventoryDemandResolver.ReservationLine line() {
        return new CheckoutInventoryDemandResolver.ReservationLine(
                LINE, "inventory-item-1", "warehouse-1", new BigDecimal("2.00"), "EA");
    }

    private static InventoryCheckoutClient.ReservationReceipt receipt(String tenant, UUID checkout, UUID sale) {
        return new InventoryCheckoutClient.ReservationReceipt(tenant, checkout, sale, "reservation-aggregate-1");
    }

    private static class FakeClient implements InventoryCheckoutClient {
        @Override public ReservationReceipt reserve(ReserveSaleRequest request) {
            return receipt(request.tenantId(), request.checkoutId(), request.saleId());
        }
        @Override public ReservationStatusSnapshot inspect(String tenantId, String reservationReference) { return new ReservationStatusSnapshot(ReservationStatus.ACTIVE); }
        @Override public void commit(String tenantId, String reservationReference, String idempotencyKey) { }
        @Override public void release(String tenantId, String reservationReference, String idempotencyKey) { }
    }
}
