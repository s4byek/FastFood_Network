import { api, badge, buttons, date, editQuantity, empty, escape, focus, heading, metric, notify, quantity, restaurant, submit, tableRegion, updatePanel } from "./ui.js";

/** @typedef {"DRAFT" | "SENT" | "CONFIRMED" | "REJECTED"} PurchaseStatus */
/**
 * @typedef {"EXPECTED" | "CANCELLED" | "DISPATCHED" | "ARRIVED" | "CHECKED_OK" | "CHECKED_FAILED" |
 *   "ACCEPTED" | "RETURN_PENDING" | "RETURNED"} DeliveryStatus
 */
/** @typedef {{id: number, status: PurchaseStatus, deliveryStatus: DeliveryStatus | null, supplier: string}} Summary */
/** @typedef {{id: number, productId: number, title: string, unit: string, quantity: number, expiresOn: string | null}} Line */
/** @typedef {{order: Summary, lines: Line[]}} Purchase */
/** @typedef {import("./ui.js").Supplier} Supplier */
/** @typedef {import("./ui.js").ProductRef} ProductRef */

/** @type {Record<PurchaseStatus, [string, string]>} */
const purchaseStatuses = {
    DRAFT: ["Черновик", ""], SENT: ["Отправлен", "warn"], CONFIRMED: ["Подтверждён", "good"],
    REJECTED: ["Поставщик отказал", "bad"]
};
/** @type {Record<DeliveryStatus, [string, string]>} */
const deliveryStatuses = {
    EXPECTED: ["Ожидается", ""], CANCELLED: ["Поставка отменена", "bad"], DISPATCHED: ["В пути", "warn"],
    ARRIVED: ["На проверку", "warn"], CHECKED_OK: ["Проверка пройдена", "good"],
    CHECKED_FAILED: ["Проверка не пройдена", "bad"], ACCEPTED: ["Принята на склад", "good"],
    RETURN_PENDING: ["Возврат оформлен", "warn"], RETURNED: ["Возвращена", "bad"]
};

/** @type {Partial<Record<DeliveryStatus, [string, string]>>} */
const deliveryActions = {
    EXPECTED: ["dispatch", "Записать отгрузку"], DISPATCHED: ["arrive", "Записать прибытие"],
    CHECKED_OK: ["accept", "Принять на склад"], CHECKED_FAILED: ["request-return", "Оформить возврат"],
    RETURN_PENDING: ["confirm-return", "Подтвердить возврат"], ACCEPTED: ["accept", "Повторить приёмку"]
};

/** @param {Summary} order */
function displayedStatus(order) {
    return order.deliveryStatus && order.status !== "SENT"
        ? deliveryStatuses[order.deliveryStatus] : purchaseStatuses[order.status];
}

/** @param {Summary} order @param {number | undefined} selected */
function purchaseButton(order, selected) {
    return `<button class="list-item" type="button" aria-pressed="${order.id === selected}" data-purchase="${order.id}">
      <span class="row"><strong>Закупка №${order.id}</strong>${badge(...displayedStatus(order))}</span><small>${escape(order.supplier)}</small>
    </button>`;
}

/** @param {Summary} order */
function purchaseAction(order) {
    const command = order.status === "DRAFT" ? ["send", "Отправить поставщику"]
        : order.status === "SENT" ? ["reply", "Получить ответ поставщика"]
        : order.deliveryStatus ? deliveryActions[order.deliveryStatus] : undefined;
    if (!command) return "";
    const emphasis = order.deliveryStatus === "ACCEPTED" ? "" : "primary";
    return `<div class="actions"><button type="button" class="btn ${emphasis}" data-purchase-action="${command[0]}">${command[1]}</button></div>`;
}

/** @param {Summary} order @param {Line[]} lines */
function inspection(order, lines) {
    if (!order.deliveryStatus || !["ARRIVED", "CHECKED_OK", "CHECKED_FAILED"].includes(order.deliveryStatus)) return "";
    return `<details class="subsection" ${order.deliveryStatus === "ARRIVED" ? "open" : ""}>
      <summary>Проверка поставки</summary>
      <form class="inline" data-inspect>
      ${lines.map(line => `<label class="field-wide">${escape(line.title)} · годен до
        <input type="date" name="line-${line.id}" value="${escape(line.expiresOn || "")}" min="${escape(restaurant.date)}" required></label>`).join("")}
      <button class="btn" type="submit">Проверка пройдена</button>
      <button class="btn danger" type="button" data-inspection-failed>Проверка не пройдена</button>
    </form></details>`;
}

/** @param {Purchase} details @param {ProductRef[]} products */
function purchaseDetails(details, products) {
    const { order, lines } = details;
    const draft = order.status === "DRAFT";
    return `<section class="panel" data-details>
      <div class="panel-head"><h2>Закупка №${order.id}</h2><span>${escape(order.supplier)}</span></div>
      <div class="actions">${badge(...purchaseStatuses[order.status])}
      ${order.deliveryStatus ? badge(...deliveryStatuses[order.deliveryStatus]) : ""}</div>
      ${lines.length ? tableRegion("Состав закупки",
      `<table><thead><tr><th>Продукт</th><th>Количество</th><th>Годен до</th><th>Действие</th></tr></thead>
      <tbody>${lines.map(line => `<tr><td>${escape(line.title)}</td><td>${quantity(line.quantity)} ${escape(line.unit)}</td>
        <td>${date(line.expiresOn)}</td><td>${draft ? `<button class="btn small" type="button" data-change-line="${line.productId}"
          aria-label="Изменить ${escape(line.title)}">Изменить</button>
        <button class="btn small danger" type="button" data-delete-line="${line.productId}"
          aria-label="Удалить ${escape(line.title)}">Удалить</button>` : "—"}</td></tr>`).join("")}</tbody></table>`) : empty("В закупке пока нет продуктов.")}
      ${draft ? `<form class="inline" data-supply-line>
          <label class="field-wide">Продукт<select name="product">${products.map(product =>
            `<option value="${product.id}">${escape(product.title)} · ${escape(product.unit)}</option>`).join("")}</select></label>
          <label class="field-number">Количество<input type="number" name="quantity" min="0.001" step="0.001" required></label>
          <button type="submit" class="btn">Сохранить продукт</button>
      </form>` : ""}
      ${inspection(order, lines)}${purchaseAction(order)}
    </section>`;
}

/** @param {import("./ui.js").View} view */
export async function renderPurchases(view) {
    /** @type {[Summary[], Supplier[], ProductRef[]]} */
    const [purchases, suppliers, products] = await Promise.all([
        api("/api/purchases"), api("/api/purchases/suppliers"), api("/api/stock")
    ]);
    const selected = purchases.find(item => item.id === view.selected) || purchases[0];
    /** @type {Purchase | null} */
    const details = selected ? await api("/api/purchases/" + selected.id) : null;
    if (!view.panel.isConnected) return;
    view.selected = selected?.id;
    updatePanel(view.panel, heading("Закупки", "Заказы поставщикам, приёмка и возвраты") +
      `<section class="panel create-panel">
        <h2>Новая закупка</h2>
        <form class="inline" data-new-purchase>
          <label class="field-wide">Поставщик<select name="supplier" required>${suppliers.map(supplier =>
            `<option value="${supplier.id}">${escape(supplier.title)}</option>`).join("")}</select></label>
          <button class="btn primary" type="submit">Создать черновик</button>
        </form>
      </section>
      <div class="metrics">${metric("Ожидают или в пути", purchases.filter(p => ["EXPECTED", "DISPATCHED"].includes(p.deliveryStatus ?? "")).length)}
      ${metric("На приёмке", purchases.filter(p => ["ARRIVED", "CHECKED_OK", "CHECKED_FAILED"].includes(p.deliveryStatus ?? "")).length)}</div>
      <div class="grid"><section class="panel"><div class="panel-head"><h2>Поставки</h2></div>
        <div class="list">${purchases.map(item => purchaseButton(item, view.selected)).join("") || empty("Создайте первый заказ поставщику.")}</div>
      </section>${details ? purchaseDetails(details, products) : ""}</div>`);

    const rerender = () => renderPurchases(view);
    submit(view.panel.querySelector("[data-new-purchase]"), async data => {
        /** @type {Purchase} */
        const result = await api("/api/purchases", "POST", { supplierId: Number(data.get("supplier")) });
        view.selected = result.order.id;
        await rerender();
        if (view.panel.isConnected) {
            focus(view.panel.querySelector("[data-details] h2"));
            notify("Черновик закупки создан.");
        }
    });
    buttons(view.panel, "[data-purchase]", async button => {
        view.selected = Number(button.dataset.purchase);
        await rerender();
    });
    if (!details) return;
    const path = "/api/purchases/" + details.order.id;
    const form = view.panel.querySelector("[data-supply-line]");
    submit(form, async data => {
        await api(path + "/lines/" + data.get("product"), "PUT", { quantity: Number(data.get("quantity")) });
        await rerender();
        if (view.panel.isConnected) notify("Состав закупки обновлён.");
    });
    buttons(view.panel, "[data-change-line]", button => {
        const line = details.lines.find(item => item.productId === Number(button.dataset.changeLine));
        if (line) editQuantity(form, "product", line.productId, line.quantity);
    });
    buttons(view.panel, "[data-delete-line]", async button => {
        await api(path + "/lines/" + button.dataset.deleteLine, "DELETE");
        await rerender();
        if (view.panel.isConnected) notify("Продукт удалён из закупки.");
    });
    submit(view.panel.querySelector("[data-inspect]"), async data => {
        const expirations = Object.fromEntries(details.lines.map(line => [line.id, data.get("line-" + line.id)]));
        await api(path + "/inspection", "POST", { suitable: true, expirations });
        await rerender();
        if (view.panel.isConnected) notify("Проверка пройдена. Поставку можно принять.");
    });
    buttons(view.panel, "[data-inspection-failed]", async () => {
        await api(path + "/inspection", "POST", { suitable: false });
        await rerender();
        if (view.panel.isConnected) notify("Проверка не пройдена. Можно оформить возврат.");
    });
    buttons(view.panel, "[data-purchase-action]", async button => {
        /** @type {Purchase} */
        const result = await api(path + "/" + button.dataset.purchaseAction, "POST");
        await rerender();
        if (view.panel.isConnected) notify(displayedStatus(result.order)[0] + ".");
    });
}
