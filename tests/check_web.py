import argparse
import json
import time
from datetime import date, timedelta
from decimal import Decimal
from urllib.error import HTTPError
from urllib.parse import urlencode
from urllib.request import Request, urlopen


class FastFood:
    def __init__(self, base_url):
        self.base_url = base_url.rstrip("/")

    def request(self, method, path, body=None, status=200):
        data = None if body is None else json.dumps(body).encode("utf-8")
        request = Request(self.base_url + "/api" + path, data=data, method=method,
                          headers={"Content-Type": "application/json"})
        try:
            response = urlopen(request, timeout=10)
        except HTTPError as error:
            response = error
        with response:
            payload = response.read()
            assert response.code == status, (method, path, response.code, payload.decode("utf-8"))
        return json.loads(payload, parse_float=Decimal) if payload else None

    def report(self, start, end=None, status=200):
        period = urlencode({"from": start, "to": end or start})
        return self.request("GET", "/report?" + period, status=status)

    def wait_report(self, day, orders, total):
        deadline = time.monotonic() + 40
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
    cancelled_id = api.request("POST", "/orders")["id"]
    path = f"/orders/{cancelled_id}"
    api.request("PUT", path + "/lines/3", {"quantity": 1})
    api.request("POST", path + "/place")
    assert api.request("POST", path + "/cancel")["status"] == "CANCELLED"
    orders = baseline["orders"] + 1
    total = baseline["total"] + order["total"]
    api.wait_report(today, orders, total)
    assert api.report(today + timedelta(days=1)) == outside
    assert api.request("POST", "/report/replay")["requeued"] > 0
    api.wait_report(today, orders, total)
    print("Заказы и отчёт — OK")


def check_stock(api):
    potato = api.stock(1)
    assert (potato["available"], potato["expired"]) == (7, 1), "Нужны свежие демонстрационные партии"
    api.request("POST", "/stock/1/consume", {"quantity": 8}, status=409)
    assert api.stock(1) == potato
    count = api.request("POST", "/stock/1/counts", {"batchId": 2, "quantity": 3})["id"]
    movement = api.request("POST", "/stock/1/consume", {"quantity": 5})
    assert [(batch["batchId"], batch["quantity"]) for batch in movement["batches"]] == [(1, 3), (2, 2)]
    assert api.stock(1)["needsPurchase"]
    api.request("POST", f"/stock/counts/{count}/apply", status=409)
    assert api.request("POST", "/stock/1/write-off")["quantity"] == 1
    count = api.request("POST", "/stock/1/counts", {"batchId": 2, "quantity": 1})["id"]
    api.request("POST", f"/stock/counts/{count}/apply")
    api.request("POST", f"/stock/counts/{count}/apply")
    assert api.stock(1)["available"] == 1
    print("Склад — OK")


def check_purchases(api, today):
    body = {"supplierId": 1, "productId": 1, "quantity": 3}
    purchase = api.request("POST", "/purchases", body)
    path = "/purchases/" + str(purchase["order"]["id"])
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
    assert api.request("POST", path + "/accept")["order"]["deliveryStatus"] == "ACCEPTED"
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
    api.request("POST", path + "/request-return")
    assert api.request("POST", path + "/confirm-return")["order"]["deliveryStatus"] == "RETURNED"
    assert api.stock(1) == accepted_stock
    print("Закупки и приёмка — OK")


def main():
    parser = argparse.ArgumentParser(description="Сквозная проверка на свежей демонстрационной базе")
    parser.add_argument("url", nargs="?", default="http://localhost:8090")
    args = parser.parse_args()
    api = FastFood(args.url)
    today = date.fromisoformat(api.request("GET", "/restaurant")["date"])
    check_orders_and_report(api, today)
    check_stock(api)
    check_purchases(api, today)


if __name__ == "__main__":
    main()
