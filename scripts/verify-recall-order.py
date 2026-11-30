"""在已准备且尚未确认的独立演示批次上控制 MySQL 锁的先后顺序。"""
import argparse
import json
import os
import re
import subprocess
import time
from concurrent.futures import ThreadPoolExecutor
from decimal import Decimal
from urllib.parse import urlsplit
from demo_api import Client


def verify(prefix, first):
    if not re.fullmatch(r"[\w-]{1,24}", prefix, re.ASCII):
        raise ValueError("请提供本轮专用的非空批号前缀")
    qc, wh = Client("qc"), Client("warehouse")
    east = next(s["id"] for s in wh.call("/stores") if s["name"] == "东店")
    complaints = qc.call("/complaints")
    def complaint(batch):
        return next(row["id"] for row in complaints if row["lotNo"] == prefix + batch)
    case = qc.call("/investigations", {"complaintAId": complaint("CR01"), "complaintBId": complaint("CK02")})
    if any(r["investigationId"] == case["id"] for r in qc.call("/recalls")):
        raise ValueError("这组批次已确认过召回，请准备一个新的前缀")
    [common] = case["comparison"]["common"]
    assert common["lot"]["lotNo"] == prefix + "B17"
    confirmation = {"investigationId": case["id"], "rootIds": [common["lot"]["id"]], "reason": "已核对两店投诉和实际投料原始行"}
    cake = prefix + "CA03"
    shipment = {"requestId": "P4-" + prefix + "extra3", "storeId": east, "lines": [{"lotNo": cake, "quantity": 3}]}

    db = urlsplit(os.environ["DB_URL"].removeprefix("jdbc:"))
    mysql = [os.getenv("MYSQL_BIN", "mysql"), "--no-defaults", "--protocol=TCP", "-h", db.hostname,
             "-P", str(db.port or 3306), "-u", os.environ["DB_USER"], "--database", db.path.lstrip("/"),
             "--default-character-set=utf8mb4", "--batch", "--skip-column-names", "--unbuffered"]
    env = dict(os.environ, MYSQL_PWD=os.environ["DB_PASSWORD"])
    def sql(query):
        return subprocess.check_output(mysql + ["-e", query], env=env, text=True).strip()
    def wait_for_sql(*prefixes):
        deadline = time.monotonic() + 8
        while time.monotonic() < deadline:
            active = sql("SELECT INFO FROM information_schema.PROCESSLIST WHERE ID<>CONNECTION_ID() AND INFO IS NOT NULL")
            for query in active.lower().splitlines():
                query = " ".join(query.replace("\\n", " ").split())
                if query.startswith(prefixes):
                    return
            time.sleep(.04)
        raise RuntimeError(f"MySQL 未观察到等待中的语句 {prefixes}")

    operations = [(wh, "/shipments", shipment), (qc, "/recalls", confirmation)]
    if first == "recall":
        operations.reverse()
    # 第三连接只占 CA03 行。第一笔过账已取得库存守卫，并阻塞在需要 CA03 的写操作上；
    # 此时再发第二个请求，等待它确实进入守卫行锁队列，才释放 CA03。
    with ThreadPoolExecutor(max_workers=2) as pool, subprocess.Popen(
            mysql, stdin=subprocess.PIPE, stdout=subprocess.PIPE, env=env, text=True) as gate:
        gate.stdin.write(f"BEGIN; SELECT COALESCE((SELECT id FROM lot WHERE lot_no='{cake}' FOR UPDATE),0);\n")
        gate.stdin.flush()
        if not int(gate.stdout.readline().strip() or 0):
            gate.communicate("ROLLBACK;\n", timeout=5)
            raise RuntimeError("找不到已准备的蛋糕测试批次")
        jobs = []
        try:
            for index, (actor, endpoint, payload) in enumerate(operations):
                jobs.append(pool.submit(actor.send, endpoint, payload))
                if index == 1:
                    wait_for_sql("select id from inventory_guard")
                elif first == "shipment":
                    wait_for_sql("update lot set on_hand")
                else:
                    wait_for_sql("insert into recall_lot", "update lot set status")
        finally:
            gate.communicate("COMMIT;\n", timeout=5)
        replies = {op[1]: job.result() for op, job in zip(operations, jobs)}

    status, result = replies["/recalls"]
    assert status == 201, replies
    number = result["recallNo"]
    status, result = replies["/shipments"]
    if first == "shipment":
        assert status == 201, replies
    else:
        assert status == 409 and result["code"] == "LOT_FROZEN" and result["recallNo"] == number, replies

    def ledger():
        # 分别聚合 warehouse、出库和任务，避免两种明细相互乘行。
        return sql(f"""SELECT
          (SELECT SUM(rl.frozen_quantity) FROM recall_lot rl JOIN lot l ON l.id=rl.lot_id
            JOIN item i ON i.id=l.item_id WHERE rl.recall_id=r.id AND i.category='FINISHED'),
          (SELECT on_hand FROM lot WHERE lot_no='{cake}'),
          (SELECT COUNT(*) FROM ship_line sl JOIN lot l ON l.id=sl.lot_id WHERE l.lot_no='{cake}'),
          SUM(CASE WHEN st.name='东店' THEN tl.expected_quantity ELSE 0 END),
          SUM(CASE WHEN st.name='西店' THEN tl.expected_quantity ELSE 0 END),
          SUM(CASE WHEN st.name='东店' AND l.lot_no='{cake}' THEN tl.expected_quantity ELSE 0 END)
          FROM recall r JOIN store_task t ON t.recall_id=r.id JOIN store st ON st.id=t.store_id
          JOIN task_line tl ON tl.task_id=t.id JOIN lot l ON l.id=tl.lot_id
          WHERE r.investigation_id={case['id']} GROUP BY r.id""")
    actual = ledger()
    totals = [Decimal(value) for value in actual.split()]
    assert totals == ([53,13,3,54,53,11] if first == "shipment" else [56,16,2,51,53,8]), actual
    if first == "shipment":
        replay = wh.send("/shipments", shipment)
        assert replay == (200, result)
        replies["shipmentReplay"] = replay
    assert qc.send("/recalls", confirmation) == (200, {"recallNo": number})
    assert ledger() == actual
    print(json.dumps({"first":first, "investigation":case["id"], "complaints":[case[k]["complaintNo"] for k in ("complaintA","complaintB")],
                      "responses":replies,"finishedFrozen":int(totals[0]),"cakeOnHand":int(totals[1]),
                      "cakeShipmentLines":int(totals[2]),"east":int(totals[3]),"west":int(totals[4]),
                      "eastCake":int(totals[5])}, ensure_ascii=False))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--prefix", required=True)
    parser.add_argument("--first", choices=["shipment", "recall"], required=True)
    options = parser.parse_args()
    verify(options.prefix, options.first)
