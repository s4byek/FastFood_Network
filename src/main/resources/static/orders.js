import { announce, api, badge, buttons, empty, escape, heading, money, moment, notify, submit, tableRegion, updatePanel } from "./ui.js";

/** @typedef {"DRAFT" | "PLACED" | "COOKING" | "READY" | "COMPLETED" | "CANCELLED"} Status */
/** @typedef {{id: number, status: Status, positions: number, total: number}} Summary */
/** @typedef {{id: number, title: string, price: number}} MenuItem */
/** @typedef {{menuItemId: number, title: string, price: number, quantity: number, prepared: boolean}} Line */
/** @typedef {{happenedAt: string, description: string}} HistoryEntry */
/** @typedef {{id: number, status: Status, lines: Line[], history: HistoryEntry[], total: number}} Order */

/** @type {Record<Status, [string, string]>} */
const labels = {
    DRAFT: ["Черновик", ""], PLACED: ["Передан на кухню", "warn"], COOKING: ["Готовится", "warn"],
    READY: ["К выдаче", "good"], COMPLETED: ["Выдан", "good"], CANCELLED: ["Отменён", "bad"]
};
/** @type {Array<[Status, string]>} */
const kitchenStages = [["PLACED", "Ждут приготовления"], ["COOKING", "Готовятся"], ["READY", "К выдаче"]];

/** @param {Summary[]} orders @param {string} screen @param {number} [selected] */
function orderList(orders, screen, selected) {
    return `<div class="list">${orders.map(order => `<a class="list-item" href="#${screen}/${order.id}"
        ${order.id === selected ? 'aria-current="true"' : ""}>
        <strong>№${order.id}</strong>${screen === "kitchen" ? "" : badge(...labels[order.status])}
        <small>${order.positions} поз. · ${money(order.total)}</small>
    </a>`).join("")}</div>`;
}

/** @type {Record<number, string>} */
const artwork = { 1: "burger", 2: "fries", 3: "wrap", 4: "lemon" };

/** @param {Order | null} order @param {MenuItem[]} menu */
function composer(order, menu) {
    const lines = order?.lines ?? [];
    const items = menu.map(item => {
        const amount = lines.find(line => line.menuItemId === item.id)?.quantity ?? 0;
        const name = escape(item.title);
        const picture = artwork[item.id];
        return `<li><button type="button" class="dish ${picture || ""}" data-add="${item.id}"
            aria-label="Добавить · ${name}" aria-describedby="price-${item.id}" ${amount >= 999 ? "disabled" : ""}>
            ${picture ? `<svg aria-hidden="true" viewBox="0 0 200 140"><use href="/menu.svg#${picture}"/></svg>` : ""}
            ${amount ? `<span class="portion">× ${amount}</span>` : ""}
            <span class="dish-info"><strong>${name}</strong><span class="money" id="price-${item.id}">${money(item.price)}</span></span>
        </button></li>`;
    }).join("");
    return `<div class="compose-grid">
        <section aria-label="Меню">
            ${items ? `<ul class="menu-list">${items}</ul>` : empty("Позиции меню пока недоступны.")}
        </section>
        <section class="panel ticket" data-details>
            <div class="panel-head"><h2>${order ? "Заказ №" + order.id : "Новый заказ"}</h2>
            ${order ? badge("Черновик") : ""}</div>
            ${lines.length ? `<ul class="ticket-lines">${lines.map(line => `<li class="ticket-line">
                <strong>${escape(line.title)}</strong>
                <form class="stepper" data-amount="${line.menuItemId}">
                    <button type="button" class="btn" aria-label="Убрать порцию · ${escape(line.title)}" data-minus="${line.menuItemId}">−</button>
                    <input name="quantity" type="number" min="1" max="999" value="${line.quantity}"
                        aria-label="Количество · ${escape(line.title)}" required>
                    <button type="button" class="btn" aria-label="Добавить порцию · ${escape(line.title)}" data-plus="${line.menuItemId}"
                        ${line.quantity >= 999 ? "disabled" : ""}>+</button>
                </form>
                <strong class="money">${money(line.price * line.quantity)}</strong>
            </li>`).join("")}</ul>` : `<div class="empty">
                <svg width="48" height="48" viewBox="0 0 48 48" fill="none" stroke="currentColor" stroke-width="2" stroke-linejoin="round" aria-hidden="true">
                  <path d="M10 42V6l5 3 5-3 4 3 5-3 5 3 4-3v36l-5-3-5 3-4-3-5 3-5-3Z"/>
                  <path d="M16 17h16m-16 6h16m-16 6h9"/>
                </svg>
                <strong>Заказ пока пуст</strong>Нажмите на блюдо в меню
            </div>`}
            <div class="ticket-total"><span>Итого</span><strong class="money">${money(order?.total ?? 0)}</strong></div>
            <div class="actions">
                <button type="button" class="btn primary" data-command="place" ${lines.length ? "" : "disabled"}>Передать на кухню</button>
                ${order ? '<button type="button" class="btn danger" data-command="cancel">Отменить</button>' : ""}
            </div>
        </section>
    </div>`;
}

/** @param {Order} order @param {boolean} kitchen */
function orderDetails(order, kitchen) {
    const cooking = order.status === "COOKING";
    const ready = order.status === "READY";
    const placed = order.status === "PLACED";
    const onKitchen = placed || cooking || ready;
    const rows = order.lines.map(line => `<tr>
        <td><strong>${escape(line.title)}</strong><small class="money">${money(line.price)} за порцию</small></td>
        <td class="number">${line.quantity}</td><td>
        ${kitchen && cooking && !line.prepared
            ? `<button class="btn small primary" type="button" data-prepare="${line.menuItemId}"
                aria-label="Готово · ${escape(line.title)}">Готово</button>`
            : line.prepared ? badge("Готово", "good") : "—"}</td></tr>`).join("");
    const progress = order.lines.filter(line => line.prepared).length;
    return `<section class="panel" data-details>
        <div class="panel-head"><h2>Заказ №${order.id}</h2>${badge(...labels[order.status])}</div>
        ${cooking ? `<p class="progress"><strong>Готово ${progress} из ${order.lines.length}</strong> <progress max="${order.lines.length}" value="${progress}" aria-label="Готовность позиций"></progress></p><p class="muted">После начала приготовления отмена недоступна.</p>` : ""}
        ${rows ? tableRegion("Позиции заказа", `<table class="dishes"><thead><tr><th>Блюдо</th><th>Порции</th><th>Готовность</th></tr></thead>
            <tbody>${rows}</tbody></table>`) : empty("В заказе нет позиций.")}
        <div class="ticket-total"><span>Итого</span><strong class="money">${money(order.total)}</strong></div>
        ${onKitchen ? `<div class="actions">
            ${kitchen && placed ? '<button type="button" class="btn primary" data-command="start">Начать приготовление</button>' : ""}
            ${ready ? '<button type="button" class="btn primary" data-command="issue">Выдать заказ</button>' : ""}
            ${!kitchen ? `<a class="btn ${placed ? "primary" : ""}" href="#kitchen/${order.id}">Открыть на кухне</a>` : ""}
            ${placed ? '<button type="button" class="btn danger" data-command="cancel">Отменить заказ</button>' : ""}
        </div>` : ""}
        <details class="subsection" data-keep-open="history"><summary>История заказа</summary>
            <ul class="history">${order.history.map(event => `<li>
                <time datetime="${escape(event.happenedAt)}">${escape(moment(event.happenedAt))}</time>
                <span>${escape(event.description)}</span></li>`).join("")}</ul>
        </details>
    </section>`;
}

/** @param {Summary[]} orders @param {number} [selected] */
function registerOrders(orders, selected) {
    const current = orders.filter(order => order.status !== "CANCELLED" && order.status !== "COMPLETED");
    const past = orders.filter(order => order.status === "CANCELLED" || order.status === "COMPLETED");
    if (!orders.length) return "";
    return `<section class="work-section">
        ${current.length ? `<div class="section-head"><h2>Текущие заказы</h2></div>${orderList(current, "orders", selected)}` : ""}
        ${past.length ? `<details class="subsection" data-keep-open="archive"
            ${past.some(order => order.id === selected) ? "open" : ""}><summary>История заказов · ${past.length}</summary>
            ${orderList(past, "orders", selected)}</details>` : ""}
    </section>`;
}

/** @param {import("./ui.js").View} view @param {boolean} kitchen */
export async function renderOrders(view, kitchen) {
    /** @type {[Summary[], MenuItem[]]} */
    const [orders, menu] = await Promise.all([api("/api/orders"), kitchen ? [] : api("/api/orders/menu")]);
    const queue = orders.filter(order => kitchenStages.some(([status]) => status === order.status)).reverse();
    const available = kitchen ? queue : orders;
    const selected = available.find(item => item.id === view.selected)
        ?? (kitchen ? queue.find(item => item.status === "READY") ?? queue.find(item => item.status === "COOKING") ?? queue[0]
            : orders.find(item => item.status === "DRAFT"));
    /** @type {Order | null} */
    const order = selected ? await api("/api/orders/" + selected.id) : null;
    if (!view.panel.isConnected) return;
    view.selected = order?.id;
    const draft = order?.status === "DRAFT" ? order : null;
    const toolbar = kitchen
        ? '<button type="button" class="btn" data-refresh>Обновить очередь</button>'
        : order ? '<button type="button" class="btn" data-new-order>Новый заказ</button>' : "";
    const title = kitchen ? "Кухня" : (order && !draft ? "Заказы" : "Меню");
    const content = kitchen ? `<div class="workspace-grid">
        <section><div class="section-head"><h2>Очередь · ${queue.length}</h2></div>
        ${queue.length ? kitchenStages.map(([status, name]) => {
            const group = queue.filter(item => item.status === status);
            return group.length ? `<section class="queue-group"><h3>${name}</h3>${orderList(group, "kitchen", view.selected)}</section>` : "";
        }).join("") : empty("Когда кассир передаст заказ, он появится здесь.")}</section>
        ${order ? orderDetails(order, true) : ""}</div>`
        : (order && !draft ? orderDetails(order, false) : composer(draft, menu)) + registerOrders(orders, view.selected);
    updatePanel(view.panel, heading(title, "", toolbar) + content);

    const rerender = () => renderOrders(view, kitchen);
    let changing = false;
    /** @param {() => Promise<void>} action */
    async function change(action) {
        if (changing) return;
        changing = true;
        try {
            await action();
        } finally {
            changing = false;
        }
    }

    /** @returns {Promise<number>} */
    async function create() {
        /** @type {Order} */
        const created = await api("/api/orders", "POST");
        return created.id;
    }

    let draftId = draft?.id;
    const amounts = new Map(draft?.lines.map(line => [line.menuItemId, line.quantity]));
    /** @param {number} item @param {number} quantity */
    async function setQuantity(item, quantity) {
        const current = amounts.get(item) ?? 0;
        if (quantity === current) return;
        await change(async () => {
            draftId ??= await create();
            view.selected = draftId;
            const path = "/api/orders/" + draftId + "/lines/" + item;
            /** @type {Order} */
            const result = quantity === 0 ? await api(path, "DELETE") : await api(path, "PUT", { quantity });
            await rerender();
            if (view.panel.isConnected) announce("Итого " + money(result.total));
        });
    }

    buttons(view.panel, "[data-new-order]", () => change(async () => {
        const id = await create();
        if (view.panel.isConnected) await view.open("orders", id);
    }));
    buttons(view.panel, "[data-refresh]", () => change(rerender));
    buttons(view.panel, "[data-plus], [data-add]", button => {
        const item = Number(button.dataset.plus ?? button.dataset.add);
        return setQuantity(item, (amounts.get(item) ?? 0) + 1);
    });
    buttons(view.panel, "[data-minus]", button => {
        const item = Number(button.dataset.minus);
        return setQuantity(item, (amounts.get(item) ?? 1) - 1);
    });
    view.panel.querySelectorAll("form[data-amount]").forEach(form => {
        if (!(form instanceof HTMLFormElement)) return;
        submit(form, data => setQuantity(Number(form.dataset.amount), Number(data.get("quantity"))));
        form.addEventListener("change", () => form.requestSubmit());
    });
    if (!order) return;

    const path = "/api/orders/" + order.id;
    buttons(view.panel, "[data-prepare]", button => change(async () => {
        /** @type {Order} */
        const result = await api(path + "/lines/" + button.dataset.prepare + "/prepare", "POST");
        await rerender();
        if (view.panel.isConnected) notify(result.status === "READY" ? "Заказ готов к выдаче." : "Позиция готова.");
    }));
    buttons(view.panel, "[data-command]", button => change(async () => {
        /** @type {Order} */
        const result = await api(path + "/" + button.dataset.command, "POST");
        await rerender();
        if (view.panel.isConnected) notify("Заказ №" + result.id + " · " + labels[result.status][0].toLowerCase());
    }));
}
