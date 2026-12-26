package tech.kayys.numou.pos.adapter.persistence;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.common.QuarkusTestResource;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tech.kayys.numou.foundation.domain.valueobject.Money;
import tech.kayys.numou.pos.domain.Sale;
import tech.kayys.numou.pos.domain.SaleChannel;
import tech.kayys.numou.pos.domain.SaleLine;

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
