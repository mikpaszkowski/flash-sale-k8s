package io.github.mikpaszkowski.flashsale.reservation.audit;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Do użytku wewnątrz klastra. Nie wystawiaj ścieżki {@code /admin} na zewnątrz. */
@RestController
class AuditController {

    private final Audit audit;

    AuditController(Audit audit) {
        this.audit = audit;
    }

    @GetMapping("/admin/audit")
    Audit.Report audit() {
        return audit.run();
    }
}
