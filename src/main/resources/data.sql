INSERT INTO menu_items (id, title, price) VALUES
    (1, 'Чизбургер', 249.00),
    (2, 'Картофель фри', 139.00),
    (3, 'Куриный ролл', 279.00),
    (4, 'Лимонад', 119.00)
ON CONFLICT (id) DO NOTHING;

INSERT INTO products (id, title, unit, minimum) VALUES
    (1, 'Картофель', 'кг', 2.500),
    (2, 'Куриное филе', 'кг', 1.500),
    (3, 'Булочки', 'шт.', 5.000),
    (4, 'Сыр', 'кг', 1.000)
ON CONFLICT (id) DO NOTHING;

INSERT INTO stock_batches (id, product_id, expires_on, remaining) VALUES
    (1, 1, (CURRENT_TIMESTAMP AT TIME ZONE 'Europe/Moscow')::date + 5, 3.000),
    (2, 1, (CURRENT_TIMESTAMP AT TIME ZONE 'Europe/Moscow')::date + 9, 4.000),
    (3, 1, (CURRENT_TIMESTAMP AT TIME ZONE 'Europe/Moscow')::date - 1, 1.000),
    (4, 2, (CURRENT_TIMESTAMP AT TIME ZONE 'Europe/Moscow')::date + 4, 5.000),
    (5, 3, (CURRENT_TIMESTAMP AT TIME ZONE 'Europe/Moscow')::date + 4, 20.000),
    (6, 4, (CURRENT_TIMESTAMP AT TIME ZONE 'Europe/Moscow')::date + 7, 3.000)
ON CONFLICT (id) DO NOTHING;

INSERT INTO suppliers (id, title, demo_accepts, demo_fail_first) VALUES
    (1, 'Городские продукты', TRUE, FALSE),
    (2, 'РезервСнаб', FALSE, FALSE),
    (3, 'Вектор', TRUE, TRUE)
ON CONFLICT (id) DO NOTHING;
