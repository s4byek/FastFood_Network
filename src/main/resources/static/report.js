import { api, buttons, escape, heading, moment, money, notify, restaurant, submit, tableRegion } from "./ui.js";

/** @param {import("./ui.js").View} view */
export async function renderReport(view) {
    view.panel.innerHTML = heading("Выданные заказы", "") + `<section class="panel report">
        <div class="section-head"><h2>Период выдачи</h2><small>${escape(restaurant.zone)}</small></div>
        <form class="inline" data-period>
          <label>Начало<input type="date" name="from" value="${escape(restaurant.date)}" required></label>
          <label>Конец<input type="date" name="to" value="${escape(restaurant.date)}" required></label>
          <button type="submit" class="btn primary">Показать отчёт</button>
        </form>
        <div class="subsection report-summary" data-report-content aria-live="polite"></div>
        <details class="subsection"><summary>Выгрузка данных</summary>
            <p class="muted">Обычно заказ появляется в отчёте в течение 10 секунд после выдачи. Чтобы обновить данные, нажмите «Показать отчёт».</p>
            <button class="btn" type="button" data-replay>Повторить выгрузку</button>
        </details>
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
            /** @type {{orders: number, total: number, pending: number, recent: {id: number, issuedAt: string, total: number}[]}} */
            const report = await api("/api/report?" + query);
            if (version !== readVersion) return;
            content.innerHTML = `<dl class="amounts"><div><dt>Выдано заказов</dt><dd>${report.orders}</dd></div>
                <div><dt>Сумма заказов</dt><dd>${money(report.total)}</dd></div>
                <div><dt>Средняя сумма</dt><dd>${report.orders ? money(report.total / report.orders) : "—"}</dd></div></dl>
                ${report.pending ? `<p class="notice">Ожидают выгрузки: ${report.pending}</p>` : ""}
                ${report.recent.length ? `<div class="subsection"><div class="section-head"><h3>Выданные заказы</h3>
                  ${report.orders > report.recent.length ? `<small>Последние ${report.recent.length} из ${report.orders}</small>` : ""}</div>
                  ${tableRegion("Выданные заказы", `<table><thead><tr><th>Заказ</th><th>Время выдачи</th><th>Сумма</th></tr></thead>
                  <tbody>${report.recent.map(order => `<tr><td><a href="#orders/${order.id}">№${order.id}</a></td>
                    <td>${escape(moment(order.issuedAt))}</td><td>${money(order.total)}</td></tr>`).join("")}</tbody></table>`)}
                  <p class="muted">Чтобы посмотреть состав, откройте заказ по номеру.</p></div>`
                  : '<p class="muted">За выбранный период заказов нет.</p>'}`;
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
        if (view.panel.isConnected) notify("Заказов в повторной выгрузке — " + result.requeued + ".");
    });
    await read(new FormData(form));
}
