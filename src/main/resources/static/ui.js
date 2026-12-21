export const restaurant = { date: "", zone: "Europe/Moscow" };

/** @typedef {{panel: HTMLElement, selected?: number, open: (screen: string, selected?: number) => Promise<void>}} View */
/** @typedef {{id: number, title: string}} Supplier */
/** @typedef {{id: number, title: string, unit: string}} ProductRef */

/**
 * @template T
 * @param {string} path
 * @param {string} [method]
 * @param {object} [data]
 * @returns {Promise<T>}
 */
export async function api(path, method = "GET", data) {
    /** @type {RequestInit} */
    const options = { method };
    if (data !== undefined) {
        options.headers = { "Content-Type": "application/json" };
        options.body = JSON.stringify(data);
    }
    let response;
    try {
        response = await fetch(path, options);
    } catch (error) {
        if (!(error instanceof TypeError)) throw error;
        throw new Error("Связь с приложением прервалась. Попробуйте ещё раз.");
    }
    const raw = await response.text();
    const result = raw && response.headers.get("content-type")?.includes("json") ? JSON.parse(raw) : null;
    if (!response.ok) {
        throw new Error(result?.message || "Операцию выполнить не удалось.");
    }
    return result;
}

/** @type {Record<string, string>} */
const entities = { "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" };
/** @param {unknown} value */
export function escape(value) {
    return String(value ?? "").replace(/[&<>"']/g, character => entities[character]);
}

const moneyFormat = new Intl.NumberFormat("ru-RU", { style: "currency", currency: "RUB" });
const quantityFormat = new Intl.NumberFormat("ru-RU", { maximumFractionDigits: 3 });
/** @param {number} value */
export const money = value => moneyFormat.format(value);
/** @param {number} value */
export const quantity = value => quantityFormat.format(value);

/** @param {Element | null} form @param {() => string} unit @param {boolean} [allowZero] */
export function configureQuantityInput(form, unit, allowZero = false) {
    if (!(form instanceof HTMLFormElement)) return () => {};
    const input = form.elements.namedItem("quantity");
    if (!(input instanceof HTMLInputElement)) return () => {};
    const refresh = () => {
        const pieces = unit() === "шт.";
        input.step = pieces ? "1" : "0.001";
        input.min = allowZero ? "0" : input.step;
        input.setCustomValidity(pieces && input.value !== "" && !Number.isInteger(input.valueAsNumber)
            ? "Для продуктов в штуках введите целое количество." : "");
    };
    input.addEventListener("input", refresh);
    refresh();
    return refresh;
}
/** @param {string | null} value */
export const date = value => value ? value.split("-").reverse().join(".") : "—";

/** @param {string | null} value */
export function moment(value) {
    return value ? new Intl.DateTimeFormat("ru-RU", {
        dateStyle: "short", timeStyle: "short", timeZone: restaurant.zone
    }).format(new Date(value)) : "—";
}

/** @param {string} text */
export function badge(text, variant = "") {
    return `<span class="status ${variant}">${escape(text)}</span>`;
}

/** @param {string} title @param {string} description */
export function heading(title, description, button = "") {
    return `<header class="screen-head"><div><h1>${title}</h1>${description ? `<p>${description}</p>` : ""}</div>${button}</header>`;
}

/** @param {string} message */
export function empty(message) {
    return `<p class="empty">${escape(message)}</p>`;
}

/** @param {string} name @param {string} markup */
export function tableRegion(name, markup) {
    return `<div class="table-wrap" role="region" aria-label="${escape(name)}" tabindex="0">${markup}</div>`;
}

/** @param {Element | null} form @param {string} selectName @param {number} id @param {number} [amount] */
export function editQuantity(form, selectName, id, amount) {
    if (!(form instanceof HTMLFormElement)) return;
    const item = form.elements.namedItem(selectName);
    const quantity = form.elements.namedItem("quantity");
    if (!(item instanceof HTMLSelectElement) || !(quantity instanceof HTMLInputElement)) return;
    item.value = String(id);
    quantity.value = amount === undefined ? "" : String(amount);
    quantity.focus();
}

/** @param {Element | null} target @param {boolean} [preventScroll] */
export function focus(target, preventScroll = false) {
    if (target instanceof HTMLElement) {
        if (target.tabIndex < 0) target.tabIndex = -1;
        target.focus({ preventScroll });
    }
}

/** @param {Element | null} target */
function dataSelector(target) {
    const data = target?.getAttributeNames().find(name => name.startsWith("data-"));
    return data ? `[${data}="${CSS.escape(target?.getAttribute(data) || "")}"]` : "";
}

/** @param {HTMLElement} panel @param {string} html */
export function updatePanel(panel, html) {
    if (!panel.isConnected) return;
    const active = document.activeElement;
    const inside = panel.contains(active);
    const expanded = new Set([...panel.querySelectorAll("details[open][data-keep-open]")]
        .map(section => section.getAttribute("data-keep-open")));
    const form = dataSelector(active?.closest("form") || null);
    let selector = dataSelector(active);
    const field = active?.getAttribute("name");
    if (!selector && form) {
        selector = field ? `${form} [name="${CSS.escape(field)}"]` : `${form} button[type="submit"]`;
    }
    panel.innerHTML = html;
    panel.querySelectorAll("details[data-keep-open]").forEach(section => {
        if (section instanceof HTMLDetailsElement && expanded.has(section.dataset.keepOpen || "")) {
            section.open = true;
        }
    });
    if (!inside) return;
    const control = selector ? panel.querySelector(selector) : null;
    if (control?.getClientRects().length) {
        focus(control, true);
    } else {
        focus(panel.querySelector("[data-details] h2") || panel.querySelector("h1"));
    }
}

const toast = document.getElementById("toast");
const statusMessage = document.getElementById("status-message");
const errorMessage = document.getElementById("error-message");
/** @type {number | undefined} */
let toastTimer;

function placeToast() {
    if (!toast || toast.hidden) return;
    toast.classList.remove("raised");
    const active = document.activeElement?.getBoundingClientRect();
    const bounds = toast.getBoundingClientRect();
    if (active && active.left < bounds.right && active.right > bounds.left
            && active.top < bounds.bottom && active.bottom > bounds.top) {
        toast.classList.add("raised");
    }
}

document.addEventListener("focusin", placeToast);

/** @param {string} message */
export function announce(message) {
    if (statusMessage) statusMessage.textContent = message;
}

/** @param {string} message */
export function notify(message, error = false) {
    if (!toast || !statusMessage || !errorMessage) return;
    clearTimeout(toastTimer);
    (error ? statusMessage : errorMessage).textContent = "";
    (error ? errorMessage : statusMessage).textContent = message;
    toast.textContent = message;
    toast.classList.toggle("error", error);
    toast.hidden = false;
    placeToast();
    toastTimer = window.setTimeout(() => { toast.hidden = true; }, error ? 8500 : 3600);
}

/** @param {HTMLElement | null} control @param {() => void | Promise<void>} perform @param {HTMLFormElement} [form] */
async function action(control, perform, form) {
    if (control?.getAttribute("aria-disabled") === "true") return;
    control?.setAttribute("aria-disabled", "true");
    const previousError = form?.nextElementSibling;
    if (previousError?.hasAttribute("data-form-error")) previousError.remove();
    try {
        await perform();
    } catch (error) {
        const message = error instanceof Error ? error.message : "Операцию выполнить не удалось.";
        if (form?.isConnected) {
            const notice = document.createElement("p");
            notice.className = "notice error";
            notice.setAttribute("role", "alert");
            notice.setAttribute("data-form-error", "");
            notice.textContent = message;
            form.after(notice);
        } else {
            notify(message, true);
        }
    } finally {
        control?.removeAttribute("aria-disabled");
    }
}

/**
 * @param {HTMLElement} panel
 * @param {string} selector
 * @param {(button: HTMLButtonElement) => void | Promise<void>} perform
 */
export function buttons(panel, selector, perform) {
    panel.querySelectorAll(selector).forEach(control => {
        if (control instanceof HTMLButtonElement) {
            control.addEventListener("click", () => void action(control, () => perform(control)));
        }
    });
}

/** @param {Element | null} form @param {(data: FormData) => void | Promise<void>} perform */
export function submit(form, perform) {
    if (!(form instanceof HTMLFormElement)) return;
    form.addEventListener("submit", event => {
        event.preventDefault();
        const data = new FormData(form);
        const control = event.submitter instanceof HTMLElement ? event.submitter : form;
        void action(control, () => perform(data), form);
    });
}
