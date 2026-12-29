-- Pattern 5: an order and the event announcing it.
create table dual_order_broken (
    id              bigserial primary key,
    client_id       text not null,
    idempotency_key text not null,
    payload         text not null,
    constraint dual_order_broken_key unique (client_id, idempotency_key)
);

create table dual_order_fixed (
    id              bigserial primary key,
    client_id       text not null,
    idempotency_key text not null,
    payload         text not null,
    constraint dual_order_fixed_key unique (client_id, idempotency_key)
);

-- Written in the same transaction as the order; a relay publishes it later.
create table outbox (
    id           bigserial primary key,
    event_id     uuid not null unique,
    topic        text not null,
    msg_key      text not null,
    payload      text not null,
    published_at timestamptz
);

-- The consumer side: what it has already handled, and the work it does once per event.
create table processed_event (
    event_id uuid primary key
);

create table shipment (
    id       bigserial primary key,
    event_id uuid not null,
    msg_key  text not null
);
