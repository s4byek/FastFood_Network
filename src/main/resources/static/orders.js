import { api, badge, buttons, editQuantity, empty, escape, focus, heading, metric, money, moment, notify, submit, tableRegion, updatePanel } from "./ui.js";

/** @typedef {"DRAFT" | "PLACED" | "COOKING" | "READY" | "COMPLETED" | "CANCELLED"} Status */
/** @typedef {{id: number, status: Status, positions: number, total: number}} Summary */
/** @typedef {{id: number, title: string, price: number}} MenuItem */
/** @typedef {{menuItemId: number, title: string, price: number, quantity: number, prepared: boolean}} Line */
/** @typedef {{happenedAt: string, description: string}} HistoryEntry */
/** @typedef {{id: number, status: Status, lines: Line[], history: HistoryEntry[], total: number}} Order */

/** @type {Record<Status, [string, string]>} */
const orderStatus = {
    DRAFT: ["Черновик", ""], PLACED: ["На кухне", "warn"], COOKING: ["Готовится", "warn"],
    READY: ["К выдаче", "good"], COMPLETED: ["Выдан", "good"], CANCELLED: ["Отменён", "bad"]
};

const actionNames = {
    place: "Передать на кухню", start: "Начать приготовление", issue: "Выдать заказ"
};
/** @type {Partial<Record<Status, keyof typeof actionNames>>} */
const primaryActions = { DRAFT: "place", PLACED: "start", READY: "issue" };

/** @param {Summary} order @param {number | undefined} selected */
function orderButton(order, selected) {
    return `<button class="list-item" type="button" aria-pressed="${order.id === selected}" data-order="${order.id}">
      <span class="row"><strong>Заказ №${order.id}</strong>${badge(...orderStatus[order.status])}</span>
      <small>${order.positions} поз. · ${money(order.total)}</small>
    </button>`;
}

/** @param {Order} order @param {MenuItem[]} menu */
function orderDetails(order, menu) {
    const draft = order.status === "DRAFT";
    const cooking = order.status === "COOKING";
    const lines = order.lines.map(line => {
        const actions = draft
            ? `<button class="btn small" type="button" data-edit="${line.menuItemId}" aria-label="Изменить ${escape(line.title)}">Изменить</button>
               <button class="btn small danger" type="button" data-remove="${line.menuItemId}" aria-label="Удалить ${escape(line.title)}">Удалить</button>`
            : cooking && !line.prepared
                ? `<button class="btn small" type="button" data-prepare="${line.menuItemId}" aria-label="Готово · ${escape(line.title)}">Готово</button>`
                : line.prepared ? badge("Готово", "good") : "—";
        return `<tr><td>${escape(line.title)}</td><td>${line.quantity}</td><td>${money(line.price)}</td><td>${actions}</td></tr>`;
    }).join("");
    const dishForm = draft ? `<form class="inline" data-dish>
        <label class="field-wide">Блюдо<select name="dish">${menu.map(item =>
            `<option value="${item.id}">${escape(item.title)} · ${money(item.price)}</option>`).join("")}</select></label>
        <label class="field-number">Количество<input name="quantity" type="number" min="1" max="999" value="1" required></label>
        <button class="btn" type="submit">Сохранить позицию</button>
    </form>` : "";
    const primary = primaryActions[order.status];
    const canTryCancel = !["COMPLETED", "CANCELLED"].includes(order.status);
    const history = order.history.map(entry =>
        `<li><time datetime="${escape(entry.happenedAt)}">${escape(moment(entry.happenedAt))}</time>
        <span>${escape(entry.description)}</span></li>`).join("");

    return `<section class="panel" data-details>
        <div class="panel-head"><h2>Заказ №${order.id}</h2>${badge(...orderStatus[order.status])}</div>
        ${lines ? tableRegion("Позиции заказа", `<table><thead><tr><th>Блюдо</th><th>Кол-во</th><th>Цена</th><th>Действие</th></tr></thead>
            <tbody>${lines}</tbody></table>`) : empty("Позиции ещё не добавлены.")}
        ${dishForm}
        <div class="subsection row"><strong>Итого</strong><strong>${money(order.total)}</strong></div>
        ${primary || canTryCancel ? `<div class="actions">
          ${primary ? `<button class="btn primary" type="button" data-order-action="${primary}">${actionNames[primary]}</button>` : ""}
          ${canTryCancel ? '<button class="btn danger" type="button" data-order-action="cancel">Отменить заказ</button>' : ""}
        </div>` : ""}
        <div class="subsection"><h3>История</h3><ul class="history">${history}</ul></div>
    </section>`;
}

/** @param {import("./ui.js").View} view @param {boolean} kitchen */
export async function renderOrders(view, kitchen) {
    /** @type {[Summary[], MenuItem[]]} */
    const [orders, menu] = await Promise.all([api("/api/orders"), kitchen ? [] : api("/api/orders/menu")]);
    const visible = kitchen ? orders.filter(order => ["PLACED", "COOKING", "READY"].includes(order.status)) : orders;
    const selected = visible.find(item => item.id === view.selected) || visible[0];
    /** @type {Order | null} */
    const order = selected ? await api("/api/orders/" + selected.id) : null;
    if (!view.panel.isConnected) return;
    view.selected = order?.id;
    const title = kitchen ? "Кухня" : "Заказы";
    const description = kitchen ? "Приготовление и выдача заказов" : "Черновики, заказы на кухне и история";
    const addButton = kitchen ? "" : '<button type="button" class="btn primary" data-new-order>Новый заказ</button>';
    const toolbar = `<div class="toolbar"><button type="button" class="btn" data-refresh>Обновить ${kitchen ? "очередь" : "список"}</button>${addButton}</div>`;
    const metricBar = `<div class="metrics">${metric("На кухне", orders.filter(o => ["PLACED", "COOKING"].includes(o.status)).length)}
      ${metric("К выдаче", orders.filter(o => o.status === "READY").length)}${metric("Выдано", orders.filter(o => o.status === "COMPLETED").length)}</div>`;
    updatePanel(view.panel, heading(title, description, toolbar) + metricBar + `<div class="grid">
      <section class="panel"><div class="panel-head"><h2>${kitchen ? "Очередь кухни" : "Список заказов"}</h2></div>
      <div class="list">${visible.length ? visible.map(item => orderButton(item, view.selected)).join("") : empty(kitchen ? "Кухня пока свободна." : "Создайте первый заказ.")}</div></section>
      ${order ? orderDetails(order, menu) : `<section class="panel">${empty(kitchen ? "Переданный на кухню заказ появится здесь." : "После создания здесь появится состав заказа.")}</section>`}
    </div>`);

    const rerender = () => renderOrders(view, kitchen);
    buttons(view.panel, "[data-refresh]", async () => {
        await rerender();
        if (view.panel.isConnected) notify(kitchen ? "Очередь кухни обновлена." : "Список заказов обновлён.");
    });
    buttons(view.panel, "[data-new-order]", async () => {
        /** @type {Order} */
        const created = await api("/api/orders", "POST");
        view.selected = created.id;
        await rerender();
        if (view.panel.isConnected) {
            focus(view.panel.querySelector("[data-details] h2"));
            notify("Черновик заказа создан.");
        }
    });
    buttons(view.panel, "[data-order]", async button => {
        view.selected = Number(button.dataset.order);
        await rerender();
    });
    if (!order) return;

    const path = "/api/orders/" + order.id;
    const dishForm = view.panel.querySelector("[data-dish]");
    submit(dishForm, async data => {
        await api(path + "/lines/" + data.get("dish"), "PUT", { quantity: Number(data.get("quantity")) });
        await rerender();
        if (view.panel.isConnected) notify("Позиция сохранена.");
    });
    buttons(view.panel, "[data-edit]", button => {
        const line = order.lines.find(item => item.menuItemId === Number(button.dataset.edit));
        if (line) editQuantity(dishForm, "dish", line.menuItemId, line.quantity);
    });
    buttons(view.panel, "[data-remove]", async button => {
        await api(path + "/lines/" + button.dataset.remove, "DELETE");
        await rerender();
        if (view.panel.isConnected) notify("Позиция удалена.");
    });
    buttons(view.panel, "[data-prepare]", async button => {
        /** @type {Order} */
        const result = await api(path + "/lines/" + button.dataset.prepare + "/prepare", "POST");
        await rerender();
        if (view.panel.isConnected) notify(result.status === "READY" ? "Заказ готов к выдаче." : "Позиция готова.");
    });
    buttons(view.panel, "[data-order-action]", async button => {
        /** @type {Order} */
        const result = await api(path + "/" + button.dataset.orderAction, "POST");
        await rerender();
        if (view.panel.isConnected) notify("Заказ №" + result.id + " · " + orderStatus[result.status][0].toLowerCase());
    });
}
