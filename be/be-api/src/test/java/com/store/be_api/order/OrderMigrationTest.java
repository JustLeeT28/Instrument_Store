package com.store.be_api.order;

import java.sql.DriverManager;
import java.util.Map;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class OrderMigrationTest {
    @Test
    void baselineUpgradesExistingOrdersWithoutAssumingPaymentOrReplayingV1() throws Exception {
        String url = "jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=PostgreSQL";
        try (var connection = DriverManager.getConnection(url, "sa", "");
             var sql = connection.createStatement()) {
            Flyway.configure().dataSource(url, "sa", "").placeholders(Map.of("snapshotType", "clob"))
                    .table("fixture_history").target(MigrationVersion.fromVersion("1")).load().migrate();
            sql.execute("""
                    insert into orders(id,status,subtotal,discount_amount,shipping_fee,total,created_at,updated_at)
                    values(random_uuid(),'confirmed',100,0,0,100,current_timestamp,current_timestamp),
                          (random_uuid(),'pending',50,0,0,50,current_timestamp,current_timestamp)
                    """);
            var upgrade = Flyway.configure().dataSource(url, "sa", "").placeholders(Map.of("snapshotType","clob"))
                    .baselineVersion("1").baselineOnMigrate(true).load();
            assertThat(upgrade.migrate().migrationsExecuted).isEqualTo(10);
            assertThat(upgrade.migrate().migrationsExecuted).isZero();
            try (var rows = sql.executeQuery("""
                    select o.status, o.payment_status, o.total from orders o
                    join order_status_history h on h.order_id=o.id and h.source='MIGRATION'
                    order by o.total desc
                    """)) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getString(1)).isEqualTo("preparing");
                assertThat(rows.getString(2)).isEqualTo("REVIEW_REQUIRED");
                assertThat(rows.getInt(3)).isEqualTo(100);
                assertThat(rows.next()).isTrue();
                assertThat(rows.getString(1)).isEqualTo("pending_payment");
                assertThat(rows.getString(2)).isEqualTo("PENDING");
                assertThat(rows.next()).isFalse();
            }
        }
    }
}
