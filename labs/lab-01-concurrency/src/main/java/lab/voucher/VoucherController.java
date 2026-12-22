package lab.voucher;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
class VoucherController {
    private final VoucherService service;

    VoucherController(VoucherService service) {
        this.service = service;
    }

    @PostMapping("/vouchers/issue")
    ResponseEntity<VoucherService.Result> issue(
        @RequestParam VoucherService.Strategy strategy,
        @RequestParam(defaultValue = "0") int retries
    ) {
        if (retries < 0 || retries > 10 || (retries != 0 && strategy != VoucherService.Strategy.OPTIMISTIC)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid retry count for strategy");
        }
        VoucherService.Result result = service.issue(strategy, retries);
        HttpStatus status = switch (result.outcome()) {
            case ISSUED -> HttpStatus.CREATED;
            case SOLD_OUT, CONFLICT -> HttpStatus.CONFLICT;
        };
        return ResponseEntity.status(status).body(result);
    }
}
