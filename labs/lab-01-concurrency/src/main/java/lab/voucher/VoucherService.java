package lab.voucher;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Service
class VoucherService {
    enum Strategy { UNLOCKED, PESSIMISTIC, OPTIMISTIC }
    enum Outcome { ISSUED, SOLD_OUT, CONFLICT }
    record Result(Outcome outcome, int attempts) {}

    private final VoucherRepository repository;
    private final TransactionTemplate transaction;

    VoucherService(VoucherRepository repository, PlatformTransactionManager manager) {
        this.repository = repository;
        transaction = new TransactionTemplate(manager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    Result issue(Strategy strategy, int retries) {
        for (int attempt = 1; ; attempt++) {
            Outcome outcome = transaction.execute(status -> issueOnce(strategy));
            if (outcome != Outcome.CONFLICT || attempt > retries) {
                return new Result(outcome, attempt);
            }
        }
    }

    private Outcome issueOnce(Strategy strategy) {
        VoucherRepository.Stock stock = repository.read(strategy == Strategy.PESSIMISTIC);
        if (stock.remaining() == 0) {
            return Outcome.SOLD_OUT;
        }

        int remaining = stock.remaining() - 1;
        if (strategy == Strategy.OPTIMISTIC) {
            if (!repository.compareAndUpdate(remaining, stock.version())) {
                return Outcome.CONFLICT;
            }
        } else {
            repository.update(remaining);
        }

        repository.recordIssue();
        return Outcome.ISSUED;
    }
}
