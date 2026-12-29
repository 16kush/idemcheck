-- Pattern 2: both order tables have the unique key. The bug is in the order of the steps.
create table charge_order_broken (
    id              bigserial primary key,
    client_id       text not null,
    idempotency_key text not null,
    payload         text not null,
    constraint charge_order_broken_key unique (client_id, idempotency_key)
);

create table charge_order_fixed (
    id              bigserial primary key,
    client_id       text not null,
    idempotency_key text not null,
    payload         text not null,
    constraint charge_order_fixed_key unique (client_id, idempotency_key)
);

-- What the payment provider has charged. It commits on its own: a rollback here does not undo it.
create table gateway_charge (
    id              bigserial primary key,
    client_id       text not null,
    idempotency_key text not null
);
