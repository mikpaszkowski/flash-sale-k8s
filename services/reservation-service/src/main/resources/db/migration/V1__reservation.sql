CREATE TABLE seat (
    id             bigint      PRIMARY KEY,
    event_id       bigint      NOT NULL,
    section_id     varchar(16) NOT NULL,
    number         int         NOT NULL,
    price          bigint      NOT NULL CHECK (price > 0),
    status         varchar(16) NOT NULL DEFAULT 'AVAILABLE' CHECK (status IN ('AVAILABLE', 'HELD', 'SOLD')),
    reservation_id uuid,
    version        bigint      NOT NULL DEFAULT 0,
    CHECK ((status = 'AVAILABLE') = (reservation_id IS NULL))
);
CREATE INDEX seat_available_idx ON seat (event_id, section_id, id) WHERE status = 'AVAILABLE';
CREATE INDEX seat_section_idx ON seat (event_id, section_id);
CREATE INDEX seat_reservation_idx ON seat (reservation_id) WHERE reservation_id IS NOT NULL;

CREATE TABLE reservation (
    id           uuid         PRIMARY KEY,
    event_id     bigint       NOT NULL,
    client_id    varchar(128) NOT NULL,
    status       varchar(16)  NOT NULL CHECK (status IN ('HELD', 'CHECKED_OUT', 'EXPIRED')),
    seat_ids     bigint[]     NOT NULL,
    total_amount bigint       NOT NULL,
    expires_at   timestamptz  NOT NULL,
    created_at   timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX reservation_expiry_idx ON reservation (expires_at) WHERE status = 'HELD';

CREATE TABLE orders (
    id               uuid         PRIMARY KEY,
    reservation_id   uuid         NOT NULL UNIQUE REFERENCES reservation (id),
    event_id         bigint       NOT NULL,
    client_id        varchar(128) NOT NULL,
    status           varchar(16)  NOT NULL
        CHECK (status IN ('AUTHORIZED', 'PAID', 'TICKET_ISSUED', 'PAYMENT_FAILED')),
    amount           bigint       NOT NULL,
    currency         varchar(3)   NOT NULL,
    authorization_id varchar(128) NOT NULL,
    created_at       timestamptz  NOT NULL DEFAULT now(),
    updated_at       timestamptz  NOT NULL DEFAULT now()
);

CREATE TABLE order_seat (
    order_id uuid    NOT NULL REFERENCES orders (id),
    seat_id  bigint  NOT NULL REFERENCES seat (id),
    active   boolean NOT NULL DEFAULT true,
    PRIMARY KEY (order_id, seat_id)
);
-- Ostatnia linia obrony: baza nie pozwoli, żeby jedno miejsce należało do dwóch aktywnych zamówień.
CREATE UNIQUE INDEX order_seat_one_active_order ON order_seat (seat_id) WHERE active;

CREATE TABLE outbox (
    id            bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    message_id    uuid         NOT NULL UNIQUE,
    topic         varchar(64)  NOT NULL,
    partition_key varchar(64)  NOT NULL,
    payload       text         NOT NULL,
    created_at    timestamptz  NOT NULL DEFAULT now(),
    published_at  timestamptz
);
CREATE INDEX outbox_unpublished_idx ON outbox (id) WHERE published_at IS NULL;

CREATE TABLE processed_message (
    message_id   uuid        PRIMARY KEY,
    processed_at timestamptz NOT NULL DEFAULT now()
);
