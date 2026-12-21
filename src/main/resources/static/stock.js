import { api, badge, buttons, configureQuantityInput, date, editQuantity, empty, escape, heading, moment, notify, quantity, restaurant, submit, tableRegion, updatePanel } from "./ui.js";

/** @typedef {{id: number, expiresOn: string, remaining: number}} Batch */
/** @typedef {{batchId: number, kind: "FEFO" | "EXPIRED" | "ADJUSTMENT", delta: number, remaining: number, createdAt: string}} Movement */
/** @typedef {{id: number, batchId: number, stockVersion: number, quantity: number, applied: boolean}} Count */
/** @typedef {import("./ui.js").Supplier} Supplier */
/**
 * @typedef {import("./ui.js").ProductRef & {
 *   available: number, minimum: number, expired: number, version: number, needsPurchase: boolean, batches: Batch[]
 * }} StockItem
 */

/** @param {StockItem} item @param {number} [selected] */
function productButton(item, selected) {
    return `<a class="list-item" href="#stock/${item.id}" ${item.id === selected ? 'aria-current="true"' : ""}>
      <strong>${escape(item.title)}</strong><span class="number">${quantity(item.available)} ${escape(item.unit)}</span>
      ${item.needsPurchase ? badge("Нужна закупка", "warn") : ""}</a>`;
}

/** @param {StockItem} item @param {Count[]} counts */
function inventoryPanel(item, counts) {
    if (!item.batches.length) return empty("Подсчёт можно записать для принятой партии.");
    return `<form class="inline" data-count>
        <label class="field-wide">Партия<select name="batch">${item.batches.map(batch =>
          `<option value="${batch.id}">№${batch.id} · остаток ${quantity(batch.remaining)} ${escape(item.unit)}</option>`).join("")}</select></label>
        <label class="field-number">Фактический остаток<input name="quantity" type="number" min="0" step="0.001" required></label>
        <button class="btn" type="submit">Записать подсчёт</button>
      </form>${counts.length ? tableRegion("Подсчёты остатков",
      `<table><thead><tr><th>Партия</th><th>Факт</th><th>Состояние</th><th>Действие</th></tr></thead>
      <tbody>${counts.map(count => {
          const stale = count.stockVersion !== item.version;
          return `<tr><td>№${count.batchId}</td><td>${quantity(count.quantity)} ${escape(item.unit)}</td>
            <td>${count.applied ? badge("Применён", "good") : stale ? badge("Устарел", "warn") : badge("Записан")}</td>
            <td>${count.applied ? "—" : stale
              ? `<button class="btn small" type="button" data-recount="${count.batchId}">Пересчитать</button>`
              : `<button class="btn small" type="button" data-apply="${count.id}"
              aria-label="Скорректировать по подсчёту №${count.id}">Скорректировать</button>`}</td></tr>`;
      }).join("")}</tbody></table>`) : ""}`;
}

/** @param {Movement[]} movements @param {string} unit */
function movementTable(movements, unit) {
    if (!movements.length) return empty("Списаний и корректировок пока нет.");
    const names = { FEFO: "Расход по FEFO", EXPIRED: "Списание просрочки", ADJUSTMENT: "Корректировка" };
    return tableRegion("Журнал движений", `<table>
      <thead><tr><th>Дата и время</th><th>Операция</th><th>Партия</th><th>Изменение, ${unit}</th><th>Остаток партии, ${unit}</th></tr></thead>
      <tbody>${movements.map(entry => `<tr><td>${moment(entry.createdAt)}</td><td>${names[entry.kind]}</td>
        <td>№${entry.batchId}</td><td>${entry.delta > 0 ? "+" : ""}${quantity(entry.delta)}</td>
        <td>${quantity(entry.remaining)}</td></tr>`).join("")}</tbody></table>`);
}

/** @param {StockItem} item @param {Count[]} counts @param {Supplier[]} suppliers @param {Movement[]} movements */
function productDetails(item, counts, suppliers, movements) {
    const unit = escape(item.unit);
    const first = item.batches.find(batch => batch.remaining > 0 && batch.expiresOn >= restaurant.date);
    const batches = item.batches.map(batch => `<tr><td>№${batch.id}</td><td>${date(batch.expiresOn)}</td>
      <td>${quantity(batch.remaining)} ${unit}</td><td>${batch.remaining === 0 ? badge("Исчерпана")
          : batch.expiresOn < restaurant.date ? badge("Просрочена", "bad")
          : batch.id === first?.id ? badge("Первая в расходе", "good") : badge("Годна", "good")}</td></tr>`).join("");
    return `<section class="panel" data-details>
      <div class="panel-head"><h2>${escape(item.title)}</h2></div>
      <dl class="amounts"><div><dt>Годный остаток</dt><dd>${quantity(item.available)} ${unit}</dd></div>
        <div><dt>Минимальный запас</dt><dd>${quantity(item.minimum)} ${unit}</dd></div>
        ${item.expired ? `<div><dt class="expired">Просрочено</dt><dd>${quantity(item.expired)} ${unit}</dd></div>` : ""}</dl>
      ${item.needsPurchase ? `<details class="notice" data-keep-open="replenish">
        <summary>Нужна закупка</summary><form class="inline" data-replenish>
          <label class="field-wide">Поставщик<select name="supplier" required>${suppliers.map(supplier =>
              `<option value="${supplier.id}">${escape(supplier.title)}</option>`).join("")}</select></label>
          <label class="field-number">Количество, ${unit}<input type="number" name="quantity" min="0.001" step="0.001"
              value="${Math.max(1, Math.ceil(item.minimum - item.available))}" required></label>
          <button class="btn" type="submit">Создать черновик закупки</button>
        </form></details>` : ""}
      <div class="section-head"><h3>Партии</h3></div>
      ${batches ? tableRegion("Партии по сроку годности", `<table><thead><tr><th>Партия</th><th>Годна до</th><th>Остаток</th><th>Состояние</th></tr></thead>
        <tbody>${batches}</tbody></table>`) : empty("Поступлений пока нет.")}
      <div class="subsection"><h3>Списание</h3>
        <p class="muted" id="fefo-hint">Сначала расходуются партии с ближайшим сроком годности (FEFO). Просрочка списывается при запуске и в полночь по времени ресторана.</p>
        <form class="inline" data-consume>
          <label class="field-number">Расход, ${unit}<input type="number" name="quantity" min="0.001" step="0.001"
              aria-describedby="fefo-hint" required></label>
          <button class="btn primary" type="submit">Списать в расход</button>
          ${item.expired ? '<button class="btn" type="button" data-write-off>Списать просрочку</button>' : ""}
        </form></div>
      <details class="subsection" data-keep-open="count"><summary>Инвентаризация</summary>${inventoryPanel(item, counts)}</details>
      <details class="subsection" data-keep-open="movements"><summary>Журнал движений</summary>${movementTable(movements, unit)}</details>
    </section>`;
}

/** @param {import("./ui.js").View} view */
export async function renderStock(view) {
    /** @type {StockItem[]} */
    const stock = await api("/api/stock");
    stock.sort((left, right) => Number(right.needsPurchase) - Number(left.needsPurchase));
    const item = stock.find(product => product.id === view.selected) ?? stock[0];
    /** @type {[Count[], Supplier[], Movement[]]} */
    const [counts, suppliers, movements] = await Promise.all([
        item ? api("/api/stock/" + item.id + "/counts") : [],
        item?.needsPurchase ? api("/api/purchases/suppliers") : [],
        item ? api("/api/stock/" + item.id + "/movements") : []
    ]);
    if (!view.panel.isConnected) return;
    view.selected = item?.id;
    const critical = stock.filter(product => product.needsPurchase).length;
    updatePanel(view.panel, heading("Склад", "") +
      `<div class="workspace-grid"><section>
        <div class="section-head"><h2>Продукты</h2>${critical ? `<small>Требуют пополнения: ${critical}</small>` : ""}</div>
        ${stock.length ? `<div class="list">${stock.map(product => productButton(product, view.selected)).join("")}</div>`
            : empty("Справочник продуктов пуст.")}
      </section>${item ? productDetails(item, counts, suppliers, movements) : ""}</div>`);
    if (!item) return;
    const rerender = () => renderStock(view);
    const path = "/api/stock/" + item.id;

    const consumeForm = view.panel.querySelector("[data-consume]");
    configureQuantityInput(consumeForm, () => item.unit);
    submit(consumeForm, async data => {
        /** @type {{quantity: number}} */
        const movement = await api(path + "/consume", "POST", { quantity: Number(data.get("quantity")) });
        await rerender();
        if (view.panel.isConnected) notify("Списано " + quantity(movement.quantity) + " " + item.unit);
    });
    buttons(view.panel, "[data-write-off]", async () => {
        /** @type {{quantity: number}} */
        const movement = await api(path + "/write-off", "POST");
        await rerender();
        if (view.panel.isConnected) notify("Списано просрочки " + quantity(movement.quantity) + " " + item.unit);
    });
    const countForm = view.panel.querySelector("[data-count]");
    configureQuantityInput(countForm, () => item.unit, true);
    submit(countForm, async data => {
        /** @type {{id: number}} */
        const count = await api(path + "/counts", "POST", {
            batchId: Number(data.get("batch")), quantity: Number(data.get("quantity"))
        });
        await rerender();
        if (view.panel.isConnected) notify("Подсчёт №" + count.id + " записан.");
    });
    buttons(view.panel, "[data-recount]", button => editQuantity(countForm, "batch", Number(button.dataset.recount)));
    buttons(view.panel, "[data-apply]", async button => {
        await api("/api/stock/counts/" + button.dataset.apply + "/apply", "POST");
        await rerender();
        if (view.panel.isConnected) notify("Остаток скорректирован.");
    });
    const replenishForm = view.panel.querySelector("[data-replenish]");
    configureQuantityInput(replenishForm, () => item.unit);
    submit(replenishForm, async data => {
        /** @type {{order: {id: number}}} */
        const created = await api("/api/purchases", "POST", {
            supplierId: Number(data.get("supplier")), productId: item.id, quantity: Number(data.get("quantity"))
        });
        if (view.panel.isConnected) {
            await view.open("purchases", created.order.id);
            notify("Черновик закупки №" + created.order.id + " создан.");
        }
    });
}
