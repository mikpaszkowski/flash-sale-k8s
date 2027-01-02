package io.github.mikpaszkowski.flashsale.paymentmock.behavior;

/** Częściowa zmiana zachowania: {@code null} oznacza „zostaw bez zmian”. */
public record BehaviorPatch(EndpointPatch authorize, EndpointPatch capture) {

    Behavior applyTo(Behavior current) {
        return new Behavior(
                authorize == null ? current.authorize() : authorize.applyTo(current.authorize()),
                capture == null ? current.capture() : capture.applyTo(current.capture()));
    }

    public record EndpointPatch(Long latencyP50Ms, Long latencyP99Ms, Double errorRate, Boolean outage) {

        EndpointBehavior applyTo(EndpointBehavior current) {
            return new EndpointBehavior(
                    latencyP50Ms == null ? current.latencyP50Ms() : latencyP50Ms,
                    latencyP99Ms == null ? current.latencyP99Ms() : latencyP99Ms,
                    errorRate == null ? current.errorRate() : errorRate,
                    outage == null ? current.outage() : outage);
        }
    }
}
