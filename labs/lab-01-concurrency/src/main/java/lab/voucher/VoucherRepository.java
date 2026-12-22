package lab.voucher;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class VoucherRepository {
    record Stock(int remaining, long version) {}

    private final JdbcClient jdbc;

    VoucherRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    Stock read(boolean lock) {
        String sql = "SELECT remaining, version FROM voucher_stock WHERE id = 1";
        if (lock) {
            sql += " FOR UPDATE";
        }
        return jdbc.sql(sql).query(Stock.class).single();
    }

    void update(int remaining) {
        jdbc.sql("UPDATE voucher_stock SET remaining = ?, version = version + 1 WHERE id = 1")
            .param(remaining).update();
    }

    boolean compareAndUpdate(int remaining, long version) {
        return jdbc.sql("""
            UPDATE voucher_stock
            SET remaining = ?, version = version + 1
            WHERE id = 1 AND version = ?
            """).params(remaining, version).update() == 1;
    }

    void recordIssue() {
        jdbc.sql("INSERT INTO voucher_issue (stock_id) VALUES (1)").update();
    }
}
