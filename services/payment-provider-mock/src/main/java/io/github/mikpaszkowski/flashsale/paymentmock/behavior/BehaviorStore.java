package io.github.mikpaszkowski.flashsale.paymentmock.behavior;

import java.util.concurrent.atomic.AtomicReference;
import org.springframework.stereotype.Component;

/** Bieżące zachowanie. Żyje w pamięci procesu, dlatego mock powinien działać w jednej replice. */
@Component
public class BehaviorStore {

    private final AtomicReference<Behavior> current;

    public BehaviorStore(Behavior initial) {
        this.current = new AtomicReference<>(initial);
    }

    public Behavior current() {
        return current.get();
    }

    /** Podmienia stan w całości; przy niepoprawnej zmianie rzuca wyjątek i niczego nie zmienia. */
    public Behavior apply(BehaviorPatch patch) {
        return current.updateAndGet(patch::applyTo);
    }
}
