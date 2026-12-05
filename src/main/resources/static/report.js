import { api, buttons, escape, heading, metric, money, notify, restaurant, submit } from "./ui.js";

/** @param {import("./ui.js").View} view */
export async function renderReport(view) {
    view.panel.innerHTML = heading("Отчёт", "Количество и сумма выданных заказов за период",
        '<button class="btn" type="button" data-replay>Повторить выгрузку</button>') + `<section class="panel">
        <div class="panel-head"><h2>Период выдачи</h2><span class="muted">${escape(restaurant.zone)}</span></div>
        <form class="inline" data-period>
          <label>Начало<input type="date" name="from" value="${escape(restaurant.date)}" required></label>
          <label>Конец<input type="date" name="to" value="${escape(restaurant.date)}" required></label>
          <button type="submit" class="btn primary">Показать отчёт</button>
        </form>
        <div class="subsection" data-report-content aria-live="polite"></div>
    </section>`;
    const form = view.panel.querySelector("form");
    const content = view.panel.querySelector("[data-report-content]");
    if (!form || !content) return;
    let readVersion = 0;

    /** @param {FormData} data */
    async function read(data) {
        if (!content) return;
        const version = ++readVersion;
        const query = new URLSearchParams({ from: String(data.get("from") ?? ""), to: String(data.get("to") ?? "") });
        content.setAttribute("aria-busy", "true");
        content.textContent = "Загружаем отчёт…";
        try {
            /** @type {{orders: number, total: number, pending: number}} */
            const report = await api("/api/report?" + query);
            if (version !== readVersion) return;
            content.innerHTML = `<div class="metrics">${metric("Выдано заказов", report.orders)}
                ${metric("Сумма заказов", money(report.total))}${metric("Ожидают выгрузки", report.pending)}</div>`;
        } catch (error) {
            if (version !== readVersion) return;
            const message = error instanceof Error ? error.message : "Попробуйте получить отчёт ещё раз.";
            content.innerHTML = `<div class="notice error">${escape(message)}</div>`;
        } finally {
            if (version === readVersion) content.removeAttribute("aria-busy");
        }
    }

    submit(form, read);
    buttons(view.panel, "[data-replay]", async () => {
        /** @type {{requeued: number}} */
        const result = await api("/api/report/replay", "POST");
        await read(new FormData(form));
        if (view.panel.isConnected) notify("Фактов отправлено на повторную выгрузку — " + result.requeued + ".");
    });
    await read(new FormData(form));
}
