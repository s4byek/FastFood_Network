import { api, badge, buttons, date, empty, escape, heading, metric, notify, quantity, restaurant, submit, tableRegion, updatePanel } from "./ui.js";

/** @typedef {{id: number, expiresOn: string, remaining: number}} Batch */
/** @typedef {{id: number, batchId: number, stockVersion: number, quantity: number, applied: boolean}} Count */
/** @typedef {import("./ui.js").Supplier} Supplier */
/**
 * @typedef {import("./ui.js").ProductRef & {
 *   available: number, minimum: number, expired: number, version: number, needsPurchase: boolean, batches: Batch[]
 * }} StockItem
 */

/** @param {StockItem} item @param {number | undefined} selected */
function productButton(item, selected) {
    return `<button class="list-item" type="button" aria-pressed="${item.id === selected}" data-product="${item.id}">
      <span class="row"><strong>${escape(item.title)}</strong>${item.needsPurchase ? badge("Дефицит", "warn") : ""}</span>
      <small>${quantity(item.available)} ${escape(item.unit)} годного запаса</small>
    </button>`;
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
      `<table><thead><tr><th>Подсчёт</th><th>Партия</th><th>Факт</th><th>Состояние</th><th>Действие</th></tr></thead>
      <tbody>${counts.map(count => `<tr><td>№${count.id}</td><td>№${count.batchId}</td>
        <td>${quantity(count.quantity)} ${escape(item.unit)}</td>
        <td>${count.applied ? badge("Применён", "good") : count.stockVersion !== item.version ? badge("Устарел", "warn") : badge("Записан")}</td>
        <td>${count.applied ? "—" : `<button class="btn small" type="button" data-apply="${count.id}"
          aria-label="Скорректировать по подсчёту №${count.id}">Скорректировать</button>`}</td>
      </tr>`).join("")}</tbody></table>`) : ""}`;
}

/** @param {StockItem} item @param {Count[]} counts @param {Supplier[]} suppliers */
function productDetails(item, counts, suppliers) {
    const batches = item.batches.map(batch => `<tr><td>№${batch.id}</td><td>${date(batch.expiresOn)}</td>
      <td>${quantity(batch.remaining)} ${escape(item.unit)}</td><td>${batch.remaining === 0 ? badge("Нет остатка")
          : batch.expiresOn < restaurant.date ? badge("Просрочена", "bad") : badge("Годна", "good")}</td></tr>`).join("");
    return `<section class="panel" data-details>
      <div class="panel-head"><h2>${escape(item.title)}</h2>${item.needsPurchase ? badge("Нужна закупка", "warn") : ""}</div>
      <div class="metrics">${metric("Годный остаток", quantity(item.available) + " " + item.unit)}
        ${metric("Критический уровень", quantity(item.minimum) + " " + item.unit)}
        ${metric("Просрочка", quantity(item.expired) + " " + item.unit)}</div>
      <h3>Партии по сроку годности</h3>
      ${batches ? tableRegion("Партии по сроку годности", `<table><thead><tr><th>Партия</th><th>Годна до</th><th>Остаток</th><th>Состояние</th></tr></thead>
        <tbody>${batches}</tbody></table>`) : empty("Поступлений пока нет.")}
      <form class="inline" data-consume>
        <label class="field-number">Расход, ${escape(item.unit)}<input type="number" name="quantity" min="0.001" step="0.001" required></label>
        <button class="btn primary" type="submit">Списать по FEFO</button>
        <button class="btn" type="button" data-write-off>Списать просрочку</button>
      </form>
      <div class="subsection"><h3>Инвентаризация</h3>${inventoryPanel(item, counts)}</div>
      ${item.needsPurchase ? `<div class="subsection"><h3>Пополнение запаса</h3>
        <form class="inline" data-replenish>
          <label class="field-wide">Поставщик<select name="supplier" required>${suppliers.map(supplier =>
              `<option value="${supplier.id}">${escape(supplier.title)}</option>`).join("")}</select></label>
          <label class="field-number">Количество<input type="number" name="quantity" min="0.001" step="0.001" value="${Math.max(1, Math.ceil(item.minimum - item.available))}" required></label>
          <button class="btn" type="submit">Создать черновик закупки</button>
        </form></div>` : ""}
    </section>`;
}

/** @param {import("./ui.js").View} view */
export async function renderStock(view) {
    /** @type {StockItem[]} */
    const stock = await api("/api/stock");
    const item = stock.find(product => product.id === view.selected) || stock[0];
    /** @type {[Count[], Supplier[]]} */
    const [counts, suppliers] = await Promise.all([
        item ? api("/api/stock/" + item.id + "/counts") : [],
        item?.needsPurchase ? api("/api/purchases/suppliers") : []
    ]);
    if (!view.panel.isConnected) return;
    view.selected = item?.id;
    const critical = stock.filter(product => product.needsPurchase).length;
    updatePanel(view.panel, heading("Склад", "Партии продуктов, расход и подсчёт остатков") +
      `<div class="metrics">${metric("Продуктов", stock.length)}${metric("На критическом уровне", critical)}</div>
      <div class="grid"><section class="panel"><div class="panel-head"><h2>Продукты</h2></div>
        <div class="list">${stock.map(product => productButton(product, view.selected)).join("") || empty("Справочник продуктов пуст.")}</div>
      </section>${item ? productDetails(item, counts, suppliers) : ""}</div>`);
    const rerender = () => renderStock(view);
    buttons(view.panel, "[data-product]", async button => {
        view.selected = Number(button.dataset.product);
        await rerender();
    });
    if (!item) return;
    const path = "/api/stock/" + item.id;

    submit(view.panel.querySelector("[data-consume]"), async data => {
        /** @type {{quantity: number}} */
        const movement = await api(path + "/consume", "POST", { quantity: Number(data.get("quantity")) });
        await rerender();
        if (view.panel.isConnected) notify("Списано " + quantity(movement.quantity) + " " + item.unit + ".");
    });
    buttons(view.panel, "[data-write-off]", async () => {
        /** @type {{quantity: number}} */
        const movement = await api(path + "/write-off", "POST");
        await rerender();
        if (view.panel.isConnected) {
            notify(movement.quantity ? "Списано просрочки " + quantity(movement.quantity) + " " + item.unit + "." : "Просроченных остатков нет.");
        }
    });
    submit(view.panel.querySelector("[data-count]"), async data => {
        /** @type {{id: number}} */
        const count = await api(path + "/counts", "POST", {
            batchId: Number(data.get("batch")), quantity: Number(data.get("quantity"))
        });
        await rerender();
        if (view.panel.isConnected) notify("Подсчёт №" + count.id + " записан. Остаток можно скорректировать по нему.");
    });
    buttons(view.panel, "[data-apply]", async button => {
        await api("/api/stock/counts/" + button.dataset.apply + "/apply", "POST");
        await rerender();
        if (view.panel.isConnected) notify("Остаток скорректирован.");
    });
    submit(view.panel.querySelector("[data-replenish]"), async data => {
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
