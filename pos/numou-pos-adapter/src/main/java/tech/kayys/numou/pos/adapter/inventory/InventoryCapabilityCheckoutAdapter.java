package tech.kayys.numou.pos.adapter.inventory;

import tech.kayys.numou.pos.application.port.out.CheckoutInventoryPort;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Adapts POS checkout operations to a host-provided Inventory capability client. */
public final class InventoryCapabilityCheckoutAdapter implements CheckoutInventoryPort {
    private final CheckoutInventoryDemandResolver demandResolver;
    private final InventoryCheckoutClient inventory;

    public InventoryCapabilityCheckoutAdapter(CheckoutInventoryDemandResolver demandResolver,
                                               InventoryCheckoutClient inventory) {
        this.demandResolver = Objects.requireNonNull(demandResolver, "demandResolver");
        this.inventory = Objects.requireNonNull(inventory, "inventory");
    }

    @Override
    public Reservation reserve(String tenantId, UUID checkoutId, UUID saleId, String idempotencyKey) {
        String tenant = required(tenantId, "tenantId");
        Objects.requireNonNull(checkoutId, "checkoutId");
        Objects.requireNonNull(saleId, "saleId");
        String key = required(idempotencyKey, "idempotencyKey");
        List<CheckoutInventoryDemandResolver.ReservationLine> lines =
                List.copyOf(Objects.requireNonNull(demandResolver.resolve(tenant, checkoutId, saleId),
                        "Inventory demand resolver returned null"));
        if (lines.isEmpty()) throw new IllegalStateException("Sale has no resolvable Inventory demand");

        InventoryCheckoutClient.ReservationReceipt receipt = Objects.requireNonNull(
                inventory.reserve(new InventoryCheckoutClient.ReserveSaleRequest(
                        tenant, checkoutId, saleId, key, lines)),
                "Inventory capability returned no reservation receipt");
        if (!receipt.tenantId().equals(tenant)
                || !receipt.checkoutId().equals(checkoutId)
                || !receipt.saleId().equals(saleId)) {
            throw new IllegalStateException("Inventory reservation receipt does not match tenant, checkout, and sale");
        }
        return new Reservation(receipt.reservationReference());
    }

    @Override
    public ReservationSnapshot inspect(String tenantId, String reservationReference) {
        InventoryCheckoutClient.ReservationStatusSnapshot snapshot = Objects.requireNonNull(
                inventory.inspect(required(tenantId, "tenantId"),
                        required(reservationReference, "reservationReference")),
                "Inventory capability returned no reservation status");
        return new ReservationSnapshot(CheckoutInventoryPort.ReservationStatus.valueOf(snapshot.status().name()));
    }

    @Override
    public void commit(String tenantId, String reservationReference, String idempotencyKey) {
        inventory.commit(required(tenantId, "tenantId"),
                required(reservationReference, "reservationReference"),
                required(idempotencyKey, "idempotencyKey"));
    }

    @Override
    public void release(String tenantId, String reservationReference, String idempotencyKey) {
        inventory.release(required(tenantId, "tenantId"),
                required(reservationReference, "reservationReference"),
                required(idempotencyKey, "idempotencyKey"));
    }

    private static String required(String value, String name) {
        Objects.requireNonNull(value, name + " is required");
        String normalized = value.trim();
        if (normalized.isEmpty()) throw new IllegalArgumentException(name + " cannot be blank");
        return normalized;
    }
}
