-- The trace the order was placed under, so the relay can publish the event in that same trace.
alter table outbox add column traceparent text;
