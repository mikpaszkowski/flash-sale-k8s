package io.github.mikpaszkowski.flashsale.events;

/** Nazwy topików Kafki. */
public final class Topics {

    public static final String ORDERS_AUTHORIZED = "orders.authorized";
    public static final String PAYMENTS_COMPLETED = "payments.completed";
    public static final String PAYMENTS_FAILED = "payments.failed";
    public static final String TICKETS_ISSUED = "tickets.issued";
    public static final String INVENTORY_CHANGED = "inventory.changed";

    private Topics() {
    }
}
