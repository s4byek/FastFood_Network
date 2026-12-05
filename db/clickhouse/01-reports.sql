CREATE TABLE IF NOT EXISTS fastfood.completed_order_facts
(
    order_id UInt64,
    issued_epoch_ms Int64,
    total Decimal(18, 2)
)
ENGINE = MergeTree
ORDER BY (issued_epoch_ms, order_id);
