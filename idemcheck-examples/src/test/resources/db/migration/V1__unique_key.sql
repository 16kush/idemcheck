-- Pattern 1: the broken table has no unique key on the idempotency key, the fixed one does.
create table unique_order_broken (
    id              bigserial primary key,
    client_id       text not null,
    idempotency_key text not null,
    payload         text not null
);

create table unique_order_fixed (
    id              bigserial primary key,
    client_id       text not null,
    idempotency_key text not null,
    payload         text not null,
    constraint unique_order_fixed_key unique (client_id, idempotency_key)
);
