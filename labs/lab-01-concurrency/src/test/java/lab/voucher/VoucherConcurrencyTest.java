package lab.voucher;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static lab.voucher.VoucherService.Outcome.*;
import static lab.voucher.VoucherService.Strategy.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.doAnswer;

@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class VoucherConcurrencyTest {
    @Container
    static final PostgreSQLContainer<?> DB = new PostgreSQLContainer<>(
        "postgres@sha256:84962f84a57fd2e6333de040999ad81cb6497e10bbf428579955fec06c5db325"
    );

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", DB::getJdbcUrl);
        properties.add("spring.datasource.username", DB::getUsername);
        properties.add("spring.datasource.password", DB::getPassword);
    }

    @Autowired VoucherService service;
    @Autowired JdbcClient jdbc;
    @Autowired PlatformTransactionManager transactionManager;
    @MockitoSpyBean VoucherRepository repository;

    @BeforeEach
    void reset() {
        jdbc.sql("DELETE FROM voucher_issue").update();
        jdbc.sql("UPDATE voucher_stock SET remaining = 1, version = 0 WHERE id = 1").update();
    }

    @Test
    void unlockedIssuesTwoVouchersFromOneUnit() throws Exception {
        synchronizeFirstReads();
        var results = concurrent(2, () -> service.issue(UNLOCKED, 0));

        assertThat(results).extracting(VoucherService.Result::outcome).containsExactly(ISSUED, ISSUED);
        assertThat(issued()).isEqualTo(2);
        assertThat(remaining()).isZero();
    }

    @Test
    void optimisticWithoutRetryReturnsAConflict() throws Exception {
        synchronizeFirstReads();
        var results = concurrent(2, () -> service.issue(OPTIMISTIC, 0));

        assertThat(results).extracting(VoucherService.Result::outcome).containsExactlyInAnyOrder(ISSUED, CONFLICT);
        assertThat(issued()).isEqualTo(1);
        assertThat(remaining()).isZero();
    }

    @Test
    void optimisticRetryReadsCommittedStockInANewTransaction() throws Exception {
        synchronizeFirstReads();
        var results = concurrent(2, () -> service.issue(OPTIMISTIC, 1));

        assertThat(results).containsExactlyInAnyOrder(
            new VoucherService.Result(ISSUED, 1), new VoucherService.Result(SOLD_OUT, 2));
        assertThat(issued()).isEqualTo(1);
        assertThat(remaining()).isZero();
    }

    @Test
    void pessimisticReadWaitsForTheRowLock() throws Exception {
        try (var executor = Executors.newSingleThreadExecutor()) {
            Future<VoucherService.Result> pending = new TransactionTemplate(transactionManager).execute(status -> {
                repository.read(true);
                var request = executor.submit(() -> service.issue(PESSIMISTIC, 0));
                await().atMost(Duration.ofSeconds(10)).until(() -> {
                    jdbc.sql("SELECT pg_stat_clear_snapshot()").query().singleRow();
                    return jdbc.sql("""
                        SELECT EXISTS (
                            SELECT 1 FROM pg_stat_activity
                            WHERE datname = current_database()
                              AND wait_event_type = 'Lock'
                              AND query LIKE '%FOR UPDATE%'
                        )
                        """).query(Boolean.class).single();
                });
                return request;
            });
            assertThat(pending.get(10, TimeUnit.SECONDS).outcome()).isEqualTo(ISSUED);
        }
        assertThat(issued()).isEqualTo(1);
    }

    @ParameterizedTest
    @EnumSource(value = VoucherService.Strategy.class, names = {"PESSIMISTIC", "OPTIMISTIC"})
    void lockedStrategiesPreserveInventoryUnderContention(VoucherService.Strategy strategy) throws Exception {
        jdbc.sql("UPDATE voucher_stock SET remaining = 10 WHERE id = 1").update();
        int retries = strategy == OPTIMISTIC ? 10 : 0;
        var results = concurrent(32, () -> service.issue(strategy, retries));

        assertThat(results.stream().filter(result -> result.outcome() == ISSUED)).hasSize(10);
        assertThat(issued()).isEqualTo(10);
        assertThat(remaining()).isZero();
    }

    private void synchronizeFirstReads() {
        var barrier = new CyclicBarrier(2);
        var reads = new AtomicInteger();
        doAnswer(call -> {
            var stock = call.callRealMethod();
            if (reads.incrementAndGet() <= 2) {
                barrier.await(10, TimeUnit.SECONDS);
            }
            return stock;
        }).when(repository).read(false);
    }

    private static List<VoucherService.Result> concurrent(int count, Callable<VoucherService.Result> request)
        throws Exception {
        var start = new CyclicBarrier(count);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var futures = new ArrayList<Future<VoucherService.Result>>();
            for (int i = 0; i < count; i++) {
                futures.add(executor.submit(() -> {
                    start.await(10, TimeUnit.SECONDS);
                    return request.call();
                }));
            }
            var results = new ArrayList<VoucherService.Result>();
            for (var future : futures) {
                results.add(future.get(20, TimeUnit.SECONDS));
            }
            return results;
        }
    }

    private int remaining() {
        return jdbc.sql("SELECT remaining FROM voucher_stock WHERE id = 1").query(Integer.class).single();
    }

    private int issued() {
        return jdbc.sql("SELECT count(*) FROM voucher_issue").query(Integer.class).single();
    }
}
