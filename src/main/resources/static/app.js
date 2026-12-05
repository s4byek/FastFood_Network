import { api, buttons, date, escape, focus, restaurant } from "./ui.js";
import { renderOrders } from "./orders.js";
import { renderStock } from "./stock.js";
import { renderPurchases } from "./purchases.js";
import { renderReport } from "./report.js";

/** @type {Record<string, (view: import("./ui.js").View) => Promise<void>>} */
const screens = {
    orders: view => renderOrders(view, false),
    kitchen: view => renderOrders(view, true),
    stock: renderStock,
    purchases: renderPurchases,
    report: renderReport
};
const workspace = document.getElementById("workspace");
const restaurantDate = document.querySelector("time");
let ready = false;

/** @param {string} screen @param {number} [selected] */
async function open(screen, selected) {
    if (location.hash !== "#" + screen) history.pushState(null, "", "#" + screen);
    await showScreen(screen, selected, true);
}

/** @param {string} screen @param {number} [selected] @param {boolean} [moveFocus] */
async function showScreen(screen, selected, moveFocus = false) {
    if (!workspace) return;
    const key = Object.hasOwn(screens, screen) ? screen : "orders";
    if (location.hash !== "#" + key) history.replaceState(null, "", "#" + key);
    document.querySelectorAll("nav [data-screen]").forEach(link => {
        if (link.getAttribute("data-screen") === key) {
            link.setAttribute("aria-current", "page");
        } else {
            link.removeAttribute("aria-current");
        }
    });
    const panel = document.createElement("section");
    panel.setAttribute("aria-busy", "true");
    panel.innerHTML = '<div class="waiting" role="status">Загружаем данные…</div>';
    workspace.replaceChildren(panel);
    try {
        await screens[key]({ panel, selected, open });
    } catch (error) {
        const message = error instanceof Error ? error.message : "Обновите раздел и попробуйте ещё раз.";
        panel.innerHTML = `<h1>Раздел временно недоступен</h1>
            <p class="notice error" role="alert">${escape(message)}</p>
            <button type="button" class="btn" data-retry>Повторить</button>`;
        buttons(panel, "[data-retry]", () => showScreen(key, selected, true));
    } finally {
        panel.removeAttribute("aria-busy");
        if (moveFocus && panel.isConnected) focus(panel.querySelector("h1"));
    }
}

window.addEventListener("hashchange", () => {
    if (ready && location.hash !== "#workspace") void showScreen(location.hash.slice(1), undefined, true);
});

async function start() {
    if (!workspace || !restaurantDate) return;
    try {
        /** @type {typeof restaurant} */
        const info = await api("/api/restaurant");
        Object.assign(restaurant, info);
        restaurantDate.dateTime = info.date;
        restaurantDate.textContent = date(info.date);
        ready = true;
        await showScreen(location.hash.slice(1));
    } catch (error) {
        const message = error instanceof Error ? error.message : "Сервер ресторана недоступен.";
        workspace.innerHTML = `<h1>Не удалось подключиться</h1><p class="notice error" role="alert">${escape(message)}</p>
            <button type="button" class="btn" data-connect>Подключиться ещё раз</button>`;
        buttons(workspace, "[data-connect]", start);
    }
}

await start();
