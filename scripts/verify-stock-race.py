"""在运行中的 BakeTrace 上建独立 QA 批次，核验两个出库请求对最后一件货的争用。"""

import json
import os
import subprocess
import time
from concurrent.futures import ThreadPoolExecutor
from threading import Barrier
from urllib.error import HTTPError
from urllib.parse import urlsplit
from urllib.request import Request, urlopen
from uuid import uuid4


def api(path, payload=None):
    url = os.getenv("API_BASE", "http://127.0.0.1:8080/api") + path
    data = json.dumps(payload).encode() if payload is not None else None
    request = Request(url, data=data, headers={"Content-Type": "application/json"})
    try:
        response = urlopen(request, timeout=20)
    except HTTPError as error:
        response = error
    with response:
        return response.status, json.load(response)


def expect(status_response, expected):
    status, response = status_response
    if status != expected:
        raise RuntimeError(f"预期 HTTP {expected}，实际 {status}，{response}")
    return response


def main():
    db = urlsplit(os.environ["DB_URL"].removeprefix("jdbc:"))
    mysql = [os.getenv("MYSQL_BIN", "mysql"), "--no-defaults", "--protocol=TCP",
             "-h", db.hostname, "-P", str(db.port or 3306), "-u", os.environ["DB_USER"],
             "--database", db.path.lstrip("/"), "--default-character-set=utf8mb4",
             "--batch", "--skip-column-names", "--unbuffered"]
    env = dict(os.environ, MYSQL_PWD=os.environ["DB_PASSWORD"])

    def sql(statement):
        return subprocess.check_output(mysql + ["-e", statement], env=env, text=True).strip()

    raw_items = expect(api("/items"), 200)
    outputs = expect(api("/output-items"), 200)
    stores = expect(api("/stores"), 200)
    powder = next(i["id"] for i in raw_items if i["name"] == "蛋糕预拌粉")
    cake = next(i["id"] for i in outputs if i["name"] == "奶油蛋糕")
    east = next(s["id"] for s in stores if s["name"] == "东店")
    prefix = "QA-P3-RACE-" + uuid4().hex[:8].upper()
    raw, finished = prefix + "-RAW", prefix + "-CAKE"
    expect(api("/receipts", {"requestId": prefix + "-R", "itemId": powder,
                             "lotNo": raw, "quantity": "100", "sourceRef": prefix}), 201)
    expect(api("/productions", {"requestId": prefix + "-P", "outputItemId": cake,
                                "outputLotNo": finished, "outputQuantity": "1",
                                "lines": [{"lotNo": raw, "quantity": "100"}]}), 201)
    if sql(f"SELECT on_hand = 1 FROM lot WHERE lot_no = '{finished}'") != "1":
        raise RuntimeError("争用前的成品仓余应为一件")

    barrier = Barrier(2)

    def ship(request_id):
        barrier.wait(timeout=5)
        return api("/shipments", {"requestId": request_id, "storeId": east,
                                  "lines": [{"lotNo": finished, "quantity": "1"}]})

    # 先在第三个连接占住守卫行，观察两个请求均已到达 MySQL，再一起放行。
    with ThreadPoolExecutor(max_workers=2) as pool, subprocess.Popen(
        mysql, stdin=subprocess.PIPE, stdout=subprocess.PIPE, env=env, text=True
    ) as gate:
        gate.stdin.write("BEGIN; SELECT id FROM inventory_guard WHERE id = 1 FOR UPDATE;\n")
        gate.stdin.flush()
        if gate.stdout.readline().strip() != "1":
            raise RuntimeError("未取得库存守卫行")
        jobs = [pool.submit(ship, prefix + suffix) for suffix in ("-A", "-B")]
        try:
            deadline = time.monotonic() + 8
            while time.monotonic() < deadline:
                queries = sql("SELECT INFO FROM information_schema.PROCESSLIST "
                              "WHERE ID <> CONNECTION_ID() AND INFO IS NOT NULL").lower().splitlines()
                waiting = sum("from inventory_guard" in q and "for update" in q for q in queries)
                if waiting >= 2:
                    break
                time.sleep(0.05)
            else:
                raise RuntimeError("未同时观察到两个守卫行锁请求，请检查数据库账号和连接")
        finally:
            gate.communicate("COMMIT;\n", timeout=5)
        outcomes = sorted((job.result() for job in jobs), key=lambda result: result[0])

    success = expect(outcomes[0], 201)
    conflict = expect(outcomes[1], 409)
    if conflict["code"] != "INSUFFICIENT_STOCK":
        raise RuntimeError(f"出库失败原因异常 {conflict}")
    rows = sql(f"""SELECT s.document_no, sl.line_no, sl.quantity = 1, l.on_hand = 0
                   FROM lot l JOIN ship_line sl ON sl.lot_id = l.id
                   JOIN shipment s ON s.id = sl.shipment_id WHERE l.lot_no = '{finished}'""")
    headers = sql(f"SELECT COUNT(*) FROM shipment WHERE request_id IN ('{prefix}-A','{prefix}-B')")
    if rows.split("\t") != [success["documentNo"], "1", "1", "1"] or headers != "1":
        raise RuntimeError(f"库存、出库单头或明细不符 {headers=} {rows=}")
    print(f"{finished} | MySQL 同时观察到 {waiting} 个守卫行请求 | "
          f"201 {success['documentNo']} / 409 {conflict['code']} | 1 张单、1 行、实发 1 件、仓余 0 件")


if __name__ == "__main__":
    main()
