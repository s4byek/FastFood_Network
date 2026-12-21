import argparse
import json
import time
from concurrent.futures import ThreadPoolExecutor
from datetime import date, timedelta
from decimal import Decimal
from urllib.error import HTTPError
from urllib.parse import urlencode
from urllib.request import Request, urlopen


class FastFood:
    def __init__(self, base_url):
        self.base_url = base_url.rstrip("/")

    def request(self, method, path, body=None, status=200, headers=None):
        data = None if body is None else json.dumps(body).encode("utf-8")
        request = Request(self.base_url + "/api" + path, data=data, method=method,
                          headers={"Content-Type": "application/json", **(headers or {})})
        try:
            response = urlopen(request, timeout=10)
        except HTTPError as error:
            response = error
        with response:
            payload = response.read()
            assert response.code == status, (method, path, response.code, payload.decode("utf-8"))
            json_response = "json" in response.headers.get("Content-Type", "")
        return json.loads(payload, parse_float=Decimal) if payload and json_response else None

    def report(self, start, end=None, status=200):
        period = urlencode({"from": start, "to": end or start})
        return self.request("GET", "/report?" + period, status=status)

    def wait_report(self, day, orders, total, timeout=40):
        deadline = time.monotonic() + timeout
        while time.monotonic() < deadline:
            report = self.report(day)
            if (report["orders"], report["total"], report["pending"]) == (orders, total, 0):
                return report
            time.sleep(0.5)
        raise AssertionError(f"В отчёте ожидалось {orders} заказов на {total}, получено {report}")

    def stock(self, product_id):
        return next(product for product in self.request("GET", "/stock") if product["id"] == product_id)


def issue_order(api):
    order_id = api.request("POST", "/orders")["id"]
    path = f"/orders/{order_id}"
    api.request("POST", path + "/place", status=409)
    api.request("PUT", path + "/lines/1", {"quantity": 1.5}, status=400)
    api.request("PUT", path + "/lines/1", {"quantity": 1})
    api.request("PUT", path + "/lines/2", {"quantity": 2})
    api.request("PUT", path + "/lines/3", {"quantity": 1})
    api.request("DELETE", path + "/lines/3")
    assert api.request("POST", path + "/place")["status"] == "PLACED"
    api.request("PUT", path + "/lines/1", {"quantity": 2}, status=409)
    api.request("POST", path + "/issue", status=409)
    api.request("POST", path + "/start")
    api.request("POST", path + "/cancel", status=409)
    assert api.request("POST", path + "/lines/1/prepare")["status"] == "COOKING"
    api.request("POST", path + "/issue", status=409)
    assert api.request("POST", path + "/lines/2/prepare")["status"] == "READY"
    order = api.request("POST", path + "/issue")
    assert order["status"] == "COMPLETED"
    assert order["total"] == 527
    assert api.request("POST", path + "/issue") == order
    return order


def check_orders_and_report(api, today):
    baseline = api.report(today)
    outside = api.report(today + timedelta(days=1))
    api.report(today + timedelta(days=1), today, status=400)
    order = issue_order(api)
    issued = time.monotonic()
    cancelled_id = api.request("POST", "/orders")["id"]
    path = f"/orders/{cancelled_id}"
    api.request("PUT", path + "/lines/3", {"quantity": 1})
    api.request("POST", path + "/place")
    assert api.request("POST", path + "/cancel")["status"] == "CANCELLED"
    orders = baseline["orders"] + 1
    total = baseline["total"] + order["total"]
    report = api.wait_report(today, orders, total, timeout=10)
    delay = time.monotonic() - issued
    assert delay <= 10, f"Заказ появился в отчёте через {delay:.2f} с"
    print(f"Обновление отчёта после выдачи — {delay:.2f} с")
    assert len(report["recent"]) == orders
    assert report["recent"][0]["id"] == order["id"]
    assert report["recent"][0]["total"] == order["total"] and report["recent"][0]["issuedAt"]
    assert api.report(today + timedelta(days=1)) == outside

    second = issue_order(api)
    orders += 1
    total += second["total"]
    report = api.wait_report(today, orders, total, timeout=10)
    assert [row["id"] for row in report["recent"][:2]] == [second["id"], order["id"]]
    assert api.request("POST", "/report/replay")["requeued"] > 0
    repeated = api.wait_report(today, orders, total)
    assert repeated["recent"] == report["recent"]
    print("Заказы и отчёт — OK")


def check_stock(api):
    potato = api.stock(1)
    assert (potato["available"], potato["expired"]) == (7, 0), "При запуске должна списаться просрочка"
    buns = api.stock(3)
    counts = api.request("GET", "/stock/3/counts")
    error = api.request("POST", "/stock/3/consume", {"quantity": 0.5}, status=400)
    assert "целое количество" in error["message"]
    api.request("POST", "/stock/3/counts", {"batchId": 5, "quantity": 1.5}, status=400)
    assert api.stock(3) == buns and api.request("GET", "/stock/3/counts") == counts
    assert api.request("POST", "/stock/2/consume", {"quantity": 0.5})["quantity"] == Decimal("0.5")
    assert api.stock(2)["available"] == Decimal("4.5")
    api.request("POST", "/stock/1/consume", {"quantity": 8}, status=409)
    assert api.stock(1) == potato
    count = api.request("POST", "/stock/1/counts", {"batchId": 2, "quantity": 3})["id"]
    movement = api.request("POST", "/stock/1/consume", {"quantity": 5})
    assert [(batch["batchId"], batch["quantity"]) for batch in movement["batches"]] == [(1, 3), (2, 2)]
    assert api.stock(1)["needsPurchase"]
    api.request("POST", f"/stock/counts/{count}/apply", status=409)
    assert api.request("POST", "/stock/1/write-off")["quantity"] == 0
    count = api.request("POST", "/stock/1/counts", {"batchId": 2, "quantity": 1})["id"]
    api.request("POST", f"/stock/counts/{count}/apply")
    api.request("POST", f"/stock/counts/{count}/apply")
    assert api.stock(1)["available"] == 1
    api.request("POST", "/stock/1/write-off")
    journal = api.request("GET", "/stock/1/movements")
    assert [(row["kind"], row["batchId"], row["delta"], row["remaining"]) for row in journal] == [
        ("ADJUSTMENT", 2, -1, 1), ("FEFO", 2, -2, 2), ("FEFO", 1, -3, 0), ("EXPIRED", 3, -1, 0)
    ], journal
    api.request("POST", "/stock/3/consume", {"quantity": 15})
    assert api.stock(3)["available"] == 5 and not api.stock(3)["needsPurchase"]
    api.request("POST", "/stock/3/consume", {"quantity": 1})
    assert api.stock(3)["needsPurchase"]
    print("Склад — OK")


def check_purchases(api, today):
    body = {"supplierId": 1, "productId": 1, "quantity": 3}
    api.request("POST", "/purchases", {"supplierId": 1, "productId": 3, "quantity": 0.5}, status=400)
    assert api.request("GET", "/purchases") == []
    purchase = api.request("POST", "/purchases", body)
    path = "/purchases/" + str(purchase["order"]["id"])
    api.request("PUT", path + "/lines/3", {"quantity": 1.5}, status=400)
    assert len(api.request("GET", path)["lines"]) == 1
    api.request("PUT", path + "/lines/3", {"quantity": 2})
    api.request("DELETE", path + "/lines/3")
    weighted = api.request("PUT", path + "/lines/1", {"quantity": 0.5})
    assert weighted["lines"][0]["quantity"] == Decimal("0.5")
    api.request("DELETE", path + "/lines/1")
    api.request("POST", path + "/send", status=409)
    purchase = api.request("PUT", path + "/lines/1", {"quantity": 3})
    line_id = purchase["lines"][0]["id"]
    assert api.request("POST", path + "/send")["order"]["deliveryStatus"] == "EXPECTED"
    api.request("POST", path + "/dispatch", status=409)
    for action in ("/reply", "/dispatch", "/arrive"):
        api.request("POST", path + action)
    api.request("POST", path + "/accept", status=409)
    exp = (today + timedelta(days=3)).isoformat()
    api.request("POST", path + "/inspection", {"suitable": True, "expirations": {}}, status=400)
    api.request("POST", path + "/inspection", {"suitable": True, "expirations": {line_id: exp}})
    with ThreadPoolExecutor(max_workers=2) as pool:
        receipts = [pool.submit(api.request, "POST", path + "/accept") for _ in range(2)]
        for result in receipts:
            assert result.result()["order"]["deliveryStatus"] == "ACCEPTED"
    accepted_stock = api.stock(1)
    assert accepted_stock["available"] == 4
    api.request("POST", path + "/accept")
    assert api.stock(1) == accepted_stock

    refused = api.request("POST", "/purchases", {**body, "supplierId": 2})
    path = "/purchases/" + str(refused["order"]["id"])
    api.request("POST", path + "/send")
    refused = api.request("POST", path + "/reply")["order"]
    assert (refused["status"], refused["deliveryStatus"]) == ("REJECTED", "CANCELLED")
    api.request("POST", path + "/dispatch", status=409)

    returned = api.request("POST", "/purchases", body)
    path = "/purchases/" + str(returned["order"]["id"])
    for action in ("/send", "/reply", "/dispatch", "/arrive"):
        api.request("POST", path + action)
    api.request("POST", path + "/inspection", {"suitable": False})
    api.request("POST", path + "/accept", status=409)
    api.request("POST", path + "/request-return", status=409)
    api.request("POST", path + "/reject", {"reason": "  "}, status=400)
    api.request("POST", path + "/reject", {"reason": "X" * 301}, status=400)
    reason = "Повреждена упаковка"
    rejected = api.request("POST", path + "/reject", {"reason": reason})["order"]
    assert rejected["deliveryStatus"] == "REJECTED" and rejected["rejectionReason"] == reason
    api.request("POST", path + "/inspection", {"suitable": False}, status=409)
    api.request("POST", path + "/request-return")
    assert api.request("POST", path + "/confirm-return")["order"]["deliveryStatus"] == "RETURNED"
    assert api.stock(1) == accepted_stock
    assert api.request("GET", path)["order"]["rejectionReason"] == reason

    draft = api.request("POST", "/purchases", {**body, "supplierId": 3})["order"]
    path = f"/purchases/{draft['id']}"
    failed = api.request("POST", path + "/send")["order"]
    assert failed["status"] == "SEND_FAILED" and failed["deliveryStatus"] is None
    api.request("POST", path + "/reply", status=409)
    sent = api.request("POST", path + "/send")["order"]
    assert sent["sendKey"] == failed["sendKey"] == f"purchase-{draft['id']}"
    assert (sent["status"], sent["deliveryStatus"]) == ("SENT", "EXPECTED")
    assert api.request("POST", path + "/send")["order"] == sent
    assert api.request("POST", path + "/reply")["order"]["status"] == "CONFIRMED"

    before_buns = api.stock(3)["available"]
    whole = api.request("POST", "/purchases", {"supplierId": 1, "productId": 3, "quantity": 2})
    path = "/purchases/" + str(whole["order"]["id"])
    for action in ("/send", "/reply", "/dispatch", "/arrive"):
        api.request("POST", path + action)
    api.request("POST", path + "/inspection", {"suitable": True, "expirations": {whole["lines"][0]["id"]: exp}})
    api.request("POST", path + "/accept")
    assert api.stock(3)["available"] == before_buns + 2
    print("Закупки и приёмка — OK")


def check_browser_policy(api):
    with urlopen(api.base_url, timeout=10) as response:
        assert "frame-ancestors 'none'" in response.headers.get("Content-Security-Policy", "")
        assert response.headers["X-Content-Type-Options"] == "nosniff"
    api.request("POST", "/orders", status=403, headers={"Origin": "https://example.test"})
    assert api.request("GET", "/orders") == []
    print("Ограничение запросов браузера — OK")


def main():
    parser = argparse.ArgumentParser(description="Сквозная проверка на свежей демонстрационной базе")
    parser.add_argument("url", nargs="?", default="http://localhost:8090")
    args = parser.parse_args()
    api = FastFood(args.url)
    today = date.fromisoformat(api.request("GET", "/restaurant")["date"])
    assert api.request("GET", "/orders") == [], "Для проверки нужен отдельный пустой экземпляр"
    assert api.request("GET", "/purchases") == [], "Для проверки нужен отдельный пустой экземпляр"
    assert (api.stock(1)["available"], api.stock(1)["expired"]) == (7, 0), "Нужны свежие партии после стартового списания"
    check_browser_policy(api)
    check_orders_and_report(api, today)
    check_stock(api)
    check_purchases(api, today)


if __name__ == "__main__":
    main()
