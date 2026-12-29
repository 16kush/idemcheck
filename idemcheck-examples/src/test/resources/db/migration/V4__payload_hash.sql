-- Pattern 4: the fixed table remembers a hash of the request each key was first used with.
create table hash_order_broken (
    id              bigserial primary key,
    client_id       text not null,
    idempotency_key text not null,
    payload         text not null,
    constraint hash_order_broken_key unique (client_id, idempotency_key)
);

create table hash_order_fixed (
    id              bigserial primary key,
    client_id       text not null,
    idempotency_key text not null,
    payload         text not null,
    request_hash    text not null,
    constraint hash_order_fixed_key unique (client_id, idempotency_key)
);
