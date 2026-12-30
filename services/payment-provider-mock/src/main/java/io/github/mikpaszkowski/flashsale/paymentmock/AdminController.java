package io.github.mikpaszkowski.flashsale.paymentmock;

import io.github.mikpaszkowski.flashsale.paymentmock.behavior.Behavior;
import io.github.mikpaszkowski.flashsale.paymentmock.behavior.BehaviorPatch;
import io.github.mikpaszkowski.flashsale.paymentmock.behavior.BehaviorStore;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Pokrętła dla scenariuszy obciążenia. Nie wystawiaj tej ścieżki poza klaster. */
@RestController
@RequestMapping("/admin/behavior")
class AdminController {

    private final BehaviorStore store;

    AdminController(BehaviorStore store) {
        this.store = store;
    }

    @GetMapping
    Behavior current() {
        return store.current();
    }

    @PostMapping
    Behavior change(@RequestBody BehaviorPatch patch) {
        return store.apply(patch);
    }

    @ExceptionHandler
    ProblemDetail invalidBehavior(IllegalArgumentException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }
}
