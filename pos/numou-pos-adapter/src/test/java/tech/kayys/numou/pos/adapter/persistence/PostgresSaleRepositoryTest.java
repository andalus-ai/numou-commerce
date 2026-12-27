package tech.kayys.numou.pos.adapter.persistence;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.common.QuarkusTestResource;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tech.kayys.numou.foundation.domain.valueobject.Money;
import tech.kayys.numou.pos.domain.Sale;
import tech.kayys.numou.pos.domain.SaleChannel;
import tech.kayys.numou.pos.domain.SaleLine;
import tech.kayys.numou.pos.domain.SaleLinePriceAdjustment;
import tech.kayys.numou.pos.domain.SaleLinePriceProvenance;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@QuarkusTest
@QuarkusTestResource(PosPostgresTestResource.class)
class PostgresSaleRepositoryTest {
    @Inject PostgresSaleRepository repository;
    @Inject DataSource dataSource;
    @Inject ObjectMapper objectMapper;

    @BeforeEach
    void clean() throws Exception {
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement()) {
            statement.executeUpdate("DELETE FROM pos_sale");
        }
    }

    @Test
    void completedSaleCannotBeReopenedByDirectRepositoryUpdate() {
        Sale open = openSale();
        repository.create(open);
        Sale completed = open.addLine(line()).complete(open.openedAt().plusSeconds(60));

        assertEquals(1, repository.update(completed, 0).version());
        assertThrows(PostgresSaleRepository.OptimisticSaleConflictException.class,
                () -> repository.update(open, 1));

        Sale persisted = repository.find(open.tenantId(), open.id()).orElseThrow().sale();
        assertEquals(Sale.Status.COMPLETED, persisted.status());
    }

    @Test
    void voidedSaleCannotBeReopenedByDirectRepositoryUpdate() {
        Sale open = openSale();
        repository.create(open);
        Sale voided = open.voidSale();

        assertEquals(1, repository.update(voided, 0).version());
        assertThrows(PostgresSaleRepository.OptimisticSaleConflictException.class,
                () -> repository.update(open, 1));

        Sale persisted = repository.find(open.tenantId(), open.id()).orElseThrow().sale();
        assertEquals(Sale.Status.VOIDED, persisted.status());
    }

    @Test
    void staleVersionCannotOverwriteAnOpenSale() {
        Sale open = openSale();
        repository.create(open);
        Sale withLine = open.addLine(line());
        assertEquals(1, repository.update(withLine, 0).version());

        assertThrows(PostgresSaleRepository.OptimisticSaleConflictException.class,
                () -> repository.update(open, 0));
        assertEquals(1, repository.find(open.tenantId(), open.id()).orElseThrow().version());
    }


    @Test
    void priceProvenanceSurvivesPostgresJsonbRoundTripWithoutLosingAdjustmentOrderOrDecimalScale()
            throws Exception {
        Sale open = openSale();
        Money base = Money.of(new BigDecimal("100.2500"), "IDR");
        Money priceAdjustment = Money.of(new BigDecimal("10.000"), "IDR");
        Money promotion = Money.of(new BigDecimal("-5.2500"), "IDR");
        SaleLinePriceProvenance provenance = new SaleLinePriceProvenance("price-list:retail-v3", base,
                java.util.List.of(
                        new SaleLinePriceAdjustment(SaleLinePriceAdjustment.Kind.PRICE_ADJUSTMENT,
                                "price-rule:weekend", priceAdjustment),
                        new SaleLinePriceAdjustment(SaleLinePriceAdjustment.Kind.PROMOTION,
                                "promotion:member-5", promotion)));
        SaleLine pricedLine = new SaleLine(UUID.randomUUID(), "item-1", "Coffee", "COFFEE",
                new BigDecimal("2.000"), "EA", Money.of(new BigDecimal("105.0000"), "IDR"),
                "offering:coffee", provenance);
        Sale sale = open.addLine(pricedLine);

        repository.create(sale);
        SaleLine persisted = repository.find(sale.tenantId(), sale.id()).orElseThrow()
                .sale().lines().get(0);

        assertNotNull(persisted.priceProvenance());
        assertEquals("price-list:retail-v3", persisted.priceProvenance().priceListReference());
        assertDecimalExactly("100.2500", persisted.priceProvenance().baseUnitPrice().amount());
        assertEquals(2, persisted.priceProvenance().adjustments().size());
        assertEquals(SaleLinePriceAdjustment.Kind.PRICE_ADJUSTMENT,
                persisted.priceProvenance().adjustments().get(0).kind());
        assertEquals("price-rule:weekend",
                persisted.priceProvenance().adjustments().get(0).sourceReference());
        assertDecimalExactly("10.000",
                persisted.priceProvenance().adjustments().get(0).amount().amount());
        assertEquals(SaleLinePriceAdjustment.Kind.PROMOTION,
                persisted.priceProvenance().adjustments().get(1).kind());
        assertEquals("promotion:member-5",
                persisted.priceProvenance().adjustments().get(1).sourceReference());
        assertDecimalExactly("-5.2500",
                persisted.priceProvenance().adjustments().get(1).amount().amount());
        assertDecimalExactly("105.0000", persisted.unitPrice().amount());
        assertEquals("offering:coffee", persisted.productOfferingReference());
    }

    @Test
    void legacySalePayloadWithoutPriceProvenanceRemainsReadable() throws Exception {
        Sale sale = openSale().addLine(line());
        JsonNode payload = objectMapper.valueToTree(sale);
        ((ObjectNode) payload.get("lines").get(0)).remove("priceProvenance");

        try (Connection connection = dataSource.getConnection();
             var statement = connection.prepareStatement(
                     "INSERT INTO pos_sale (tenant_id, sale_id, version, sale_payload) VALUES (?, ?, 0, ?::jsonb)")) {
            statement.setObject(1, sale.tenantId());
            statement.setObject(2, sale.id());
            statement.setString(3, objectMapper.writeValueAsString(payload));
            assertEquals(1, statement.executeUpdate());
        }

        SaleLine persisted = repository.find(sale.tenantId(), sale.id()).orElseThrow()
                .sale().lines().get(0);
        assertNull(persisted.priceProvenance());
        assertEquals("item-1", persisted.itemReference());
        assertDecimalExactly("15000", persisted.unitPrice().amount());
    }

    private static void assertDecimalExactly(String expected, BigDecimal actual) {
        assertEquals(new BigDecimal(expected), actual,
                "decimal value and scale should survive JSONB persistence");
    }

    private static Sale openSale() {
        return Sale.open(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), UUID.randomUUID(), SaleChannel.POS, "IDR",
                Instant.parse("2026-12-01T10:00:00Z"));
    }

    private static SaleLine line() {
        return new SaleLine(UUID.randomUUID(), "item-1", "Coffee", "COFFEE",
                BigDecimal.ONE, "EA", Money.of(new BigDecimal("15000"), "IDR"));
    }
}
