import { api, badge, buttons, configureQuantityInput, date, editQuantity, empty, escape, heading, notify, quantity, restaurant, submit, tableRegion, updatePanel } from "./ui.js";

/** @typedef {"DRAFT" | "SEND_FAILED" | "SENT" | "CONFIRMED" | "REJECTED"} PurchaseStatus */
/**
 * @typedef {"EXPECTED" | "CANCELLED" | "DISPATCHED" | "ARRIVED" | "CHECKED_OK" | "CHECKED_FAILED" | "REJECTED" |
 *   "ACCEPTED" | "RETURN_PENDING" | "RETURNED"} DeliveryStatus
 */
/** @typedef {{id: number, status: PurchaseStatus, deliveryStatus: DeliveryStatus | null, supplier: string, sendKey: string, rejectionReason: string | null}} Summary */
/** @typedef {{id: number, productId: number, title: string, unit: string, quantity: number, expiresOn: string | null}} Line */
/** @typedef {{order: Summary, lines: Line[]}} Purchase */
/** @typedef {import("./ui.js").Supplier} Supplier */
/** @typedef {import("./ui.js").ProductRef} ProductRef */

/** @type {Record<PurchaseStatus, [string, string]>} */
const purchaseStatuses = {
    SEND_FAILED: ["Сбой отправки", "bad"],
    DRAFT: ["Черновик", ""], SENT: ["Ждём ответ поставщика", "warn"], CONFIRMED: ["Подтверждён", "good"],
    REJECTED: ["Поставщик отказал", "bad"]
};
/** @type {Record<DeliveryStatus, [string, string]>} */
const deliveryStatuses = {
    EXPECTED: ["Ожидает отгрузки", ""], CANCELLED: ["Поставка отменена", "bad"], DISPATCHED: ["В пути", "warn"],
    ARRIVED: ["Ждёт проверки", "warn"], CHECKED_OK: ["Проверена", "good"], CHECKED_FAILED: ["Проверка не пройдена", "bad"],
    REJECTED: ["Поставка отклонена", "bad"],
    ACCEPTED: ["Принята на склад", "good"], RETURN_PENDING: ["Возврат оформлен", "warn"], RETURNED: ["Возвращена", "bad"]
};
/** @type {Partial<Record<DeliveryStatus, [string, string]>>} */
const deliveryActions = {
    EXPECTED: ["dispatch", "Записать отгрузку"], DISPATCHED: ["arrive", "Записать прибытие"],
    CHECKED_OK: ["accept", "Принять на склад"], REJECTED: ["request-return", "Оформить возврат"],
    RETURN_PENDING: ["confirm-return", "Подтвердить возврат"]
};

/** @param {Summary} order */
function displayedStatus(order) {
    return order.status === "CONFIRMED" && order.deliveryStatus
        ? deliveryStatuses[order.deliveryStatus] : purchaseStatuses[order.status];
}

/** @param {Summary} order */
function finished(order) {
    return ["ACCEPTED", "CANCELLED", "RETURNED"].includes(order.deliveryStatus ?? "");
}

/** @param {Summary[]} orders @param {number} [selected] */
function purchaseList(orders, selected) {
    return `<div class="list">${orders.map(order => `<a class="list-item" href="#purchases/${order.id}"
        ${order.id === selected ? 'aria-current="true"' : ""}>
        <strong>№${order.id}</strong>${badge(...displayedStatus(order))}<small>${escape(order.supplier)}</small>
    </a>`).join("")}</div>`;
}

/** @param {Summary} order */
function timeline(order) {
    const status = order.deliveryStatus ?? "";
    const stage = finished(order) || ["REJECTED", "RETURN_PENDING"].includes(status) ? 3 : order.status !== "CONFIRMED" ? 0
        : ["EXPECTED", "DISPATCHED"].includes(status) ? 1 : 2;
    return `<ol class="timeline" aria-label="Этапы поставки">
        ${["Заказ поставщику", "Доставка", "Проверка", "Завершение"].map((name, index) =>
            `<li ${index === stage ? 'aria-current="step"' : ""}>${name}</li>`).join("")}</ol>`;
}

/** @param {Summary} order @param {Line[]} lines */
function purchaseAction(order, lines) {
    if (order.deliveryStatus === "ACCEPTED") {
        return `<div class="actions"><a class="btn" href="#stock/${lines[0].productId}">Открыть на складе</a></div>
          <details class="subsection" data-keep-open="receipt-actions"><summary>Действия с поставкой</summary>
          <button type="button" class="btn" data-purchase-action="accept">Повторить приёмку</button></details>`;
    }
    if (order.deliveryStatus === "CHECKED_FAILED") {
        return `<p>После отклонения изменить результат проверки будет нельзя.</p>
          <form class="inline" data-reject>
            <label class="field-wide">Причина отклонения<input name="reason" maxlength="300" required></label>
            <button type="submit" class="btn danger">Отклонить поставку</button>
          </form>`;
    }
    const command = order.status === "DRAFT" ? ["send", "Отправить поставщику"]
        : order.status === "SEND_FAILED" ? ["send", "Повторить отправку"]
        : order.status === "SENT" ? ["reply", "Получить ответ поставщика"]
        : order.deliveryStatus ? deliveryActions[order.deliveryStatus] : undefined;
    if (!command) return "";
    const disabled = order.status === "DRAFT" && !lines.length ? "disabled" : "";
    return `<div class="actions"><button type="button" class="btn primary" data-purchase-action="${command[0]}"
      ${disabled}>${command[1]}</button></div>`;
}

/** @param {Summary} order @param {Line[]} lines */
function inspection(order, lines) {
    if (!["ARRIVED", "CHECKED_OK", "CHECKED_FAILED"].includes(order.deliveryStatus ?? "")) return "";
    const arrived = order.deliveryStatus === "ARRIVED";
    return `<details class="subsection" ${arrived ? "open" : ""}>
      <summary>${arrived ? "Проверка поставки" : "Изменить результат проверки"}</summary>
      <form class="inline" data-inspect>
      ${lines.map(line => `<label class="field-wide">${escape(line.title)} · годен до
        <input type="date" name="line-${line.id}" value="${escape(line.expiresOn || "")}" min="${escape(restaurant.date)}" required></label>`).join("")}
      <button class="btn primary" type="submit">Проверка пройдена</button>
      <button class="btn danger" type="button" data-inspection-failed>Проверка не пройдена</button>
    </form></details>`;
}

/** @param {Purchase} details @param {ProductRef[]} products */
function purchaseDetails(details, products) {
    const { order, lines } = details;
    const draft = order.status === "DRAFT";
    return `<section class="panel" data-details>
      <div class="panel-head"><div><h2>Закупка №${order.id}</h2><p class="muted">${escape(order.supplier)}</p></div>
        ${badge(...displayedStatus(order))}</div>
      ${timeline(order)}
      ${order.status === "SEND_FAILED" ? "<p>Связь с поставщиком прервалась. Отправьте заказ ещё раз.</p>" : ""}
      ${order.status !== "DRAFT" ? `<p class="muted">Код отправки · ${escape(order.sendKey)}</p>` : ""}
      ${order.rejectionReason ? `<p>Причина отклонения · ${escape(order.rejectionReason)}</p>` : ""}
      <div class="section-head"><h3>Состав поставки</h3></div>
      ${lines.length ? tableRegion("Состав закупки",
      `<table><thead><tr><th>Продукт</th><th>Количество</th><th>Годен до</th>${draft ? "<th>Действие</th>" : ""}</tr></thead>
      <tbody>${lines.map(line => `<tr><td>${escape(line.title)}</td><td>${quantity(line.quantity)} ${escape(line.unit)}</td>
        <td>${date(line.expiresOn)}</td>${draft ? `<td><button class="btn small" type="button" data-change-line="${line.productId}"
          aria-label="Изменить ${escape(line.title)}">Изменить</button>
        <button class="btn small danger" type="button" data-delete-line="${line.productId}"
          aria-label="Удалить ${escape(line.title)}">Удалить</button></td>` : ""}</tr>`).join("")}</tbody></table>`)
        : empty("Добавьте продукты для заказа поставщику.")}
      ${draft ? `<form class="inline" data-supply-line>
          <label class="field-wide">Продукт<select name="product">${products.map(product =>
            `<option value="${product.id}">${escape(product.title)} · ${escape(product.unit)}</option>`).join("")}</select></label>
          <label class="field-number">Количество<input type="number" name="quantity" min="0.001" step="0.001" required></label>
          <button type="submit" class="btn">Сохранить продукт</button>
      </form>` : ""}
      ${purchaseAction(order, lines)}${inspection(order, lines)}
    </section>`;
}

/** @param {import("./ui.js").View} view */
export async function renderPurchases(view) {
    /** @type {[Summary[], Supplier[], ProductRef[]]} */
    const [purchases, suppliers, products] = await Promise.all([
        api("/api/purchases"), api("/api/purchases/suppliers"), api("/api/stock")
    ]);
    const active = purchases.filter(order => !finished(order));
    const previous = purchases.filter(finished);
    const selected = purchases.find(item => item.id === view.selected) ?? active[0];
    /** @type {Purchase | null} */
    const details = selected ? await api("/api/purchases/" + selected.id) : null;
    if (!view.panel.isConnected) return;
    view.selected = selected?.id;
    updatePanel(view.panel, heading("Закупки", "") +
      `<details class="panel new-purchase" data-keep-open="new-purchase" ${!active.length && !details ? "open" : ""}>
        <summary>Новая закупка</summary><form class="inline" data-new-purchase>
          <label class="field-wide">Поставщик<select name="supplier" required>${suppliers.map(supplier =>
            `<option value="${supplier.id}">${escape(supplier.title)}</option>`).join("")}</select></label>
          <button class="btn primary" type="submit">Создать черновик</button>
        </form></details>
      <div class="workspace-grid"><section>
        <div class="section-head"><h2>Активные закупки</h2></div>
        ${active.length ? purchaseList(active, view.selected) : empty("Активных закупок нет.")}
        ${previous.length ? `<details class="subsection" data-keep-open="archive"
          ${previous.some(item => item.id === view.selected) ? "open" : ""}><summary>Завершённые · ${previous.length}</summary>
          ${purchaseList(previous, view.selected)}</details>` : ""}
      </section>${details ? purchaseDetails(details, products) : ""}</div>`);

    const rerender = () => renderPurchases(view);
    submit(view.panel.querySelector("[data-new-purchase]"), async data => {
        /** @type {Purchase} */
        const result = await api("/api/purchases", "POST", { supplierId: Number(data.get("supplier")) });
        if (view.panel.isConnected) {
            await view.open("purchases", result.order.id);
            notify("Черновик закупки создан.");
        }
    });
    if (!details) return;
    const path = "/api/purchases/" + details.order.id;
    const form = view.panel.querySelector("[data-supply-line]");
    const productSelect = form?.querySelector('[name="product"]');
    const refreshQuantity = configureQuantityInput(form, () => {
        const id = productSelect instanceof HTMLSelectElement ? Number(productSelect.value) : 0;
        return products.find(product => product.id === id)?.unit ?? "";
    });
    productSelect?.addEventListener("change", refreshQuantity);
    submit(form, async data => {
        await api(path + "/lines/" + data.get("product"), "PUT", { quantity: Number(data.get("quantity")) });
        await rerender();
        if (view.panel.isConnected) notify("Состав закупки сохранён.");
    });
    buttons(view.panel, "[data-change-line]", button => {
        const line = details.lines.find(item => item.productId === Number(button.dataset.changeLine));
        if (line) {
            editQuantity(form, "product", line.productId, line.quantity);
            refreshQuantity();
        }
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
        if (view.panel.isConnected) notify("Проверка не пройдена. Укажите причину отклонения.");
    });
    submit(view.panel.querySelector("[data-reject]"), async data => {
        await api(path + "/reject", "POST", { reason: data.get("reason") });
        await rerender();
        if (view.panel.isConnected) notify("Поставка отклонена. Можно оформить возврат.");
    });
    buttons(view.panel, "[data-purchase-action]", async button => {
        /** @type {Purchase} */
        const result = await api(path + "/" + button.dataset.purchaseAction, "POST");
        await rerender();
        if (view.panel.isConnected) notify(displayedStatus(result.order)[0] + ".", result.order.status === "SEND_FAILED");
    });
}
