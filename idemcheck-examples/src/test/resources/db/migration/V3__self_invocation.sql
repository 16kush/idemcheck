-- Pattern 3: an order and its ledger entry must be written together or not at all.
create table selfcall_order_broken (
    id              bigserial primary key,
    client_id       text not null,
    idempotency_key text not null,
    payload         text not null,
    constraint selfcall_order_broken_key unique (client_id, idempotency_key)
);

create table selfcall_order_fixed (
    id              bigserial primary key,
    client_id       text not null,
    idempotency_key text not null,
    payload         text not null,
    constraint selfcall_order_fixed_key unique (client_id, idempotency_key)
);

create table ledger_entry (
    id              bigserial primary key,
    client_id       text not null,
    idempotency_key text not null
);
