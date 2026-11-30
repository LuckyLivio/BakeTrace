"""通过实际业务接口过账第六节的演示账本，使用新前缀可以开始另一轮。"""
import argparse
import json
import re
from urllib.parse import urlencode
from demo_api import Client


def prepare(prefix):
    if not re.fullmatch(r"[A-Za-z0-9_-]{0,24}", prefix):
        raise ValueError("前缀限 24 个英文字母、数字、下划线或短横线")
    warehouse, qc = Client("warehouse"), Client("qc")
    items = {row["name"]: row["id"] for row in warehouse.call("/items") + warehouse.call("/output-items")}
    stores = {row["name"]: row["id"] for row in warehouse.call("/stores")}
    def lot(name):
        return prefix + name

    def key(name):
        return "P4-" + prefix + name

    for number, name, batch, grams in [
        ("R01","黄油","B17",5000), ("R02","黄油","B18",2000), ("R03","外购可颂基础面团","W11",3000),
        ("R04","曲奇预拌粉","W12",1600), ("R05","淡奶油","M01",4000), ("R06","蛋液","E01",1800),
        ("R07","蛋糕预拌粉","W13",2400),
    ]:
        warehouse.call("/receipts", {"requestId": key(number), "itemId": items[name], "lotNo": lot(batch),
                                     "quantity": grams, "sourceRef": key(number)})
    def lines(entries):
        return [{"lotNo": lot(batch), "quantity": qty} for batch, qty in entries]

    for number, name, batch, qty, used in [
        ("P01","可颂","CR01",50,[("B17",1000),("W11",3000)]),
        ("P02","曲奇","CK02",80,[("B17",800),("W12",1600)]),
        ("P03","奶油馅","F03",3500,[("B17",1500),("M01",2000)]),
        ("P04","奶油馅","F04",3500,[("B18",1500),("M01",2000)]),
        ("P05","奶油蛋糕","CA03",30,[("F03",3000),("E01",900),("W13",1200)]),
        ("P06","奶油蛋糕","CA04",30,[("F04",3000),("E01",900),("W13",1200)]),
    ]:
        warehouse.call("/productions", {"requestId": key(number), "outputItemId": items[name], "outputLotNo": lot(batch),
                                       "outputQuantity": qty, "lines": lines(used)})
    complaints = []
    for number, store, user, quantities, batch, note in [
        ("D01","东店","east",[18,25,8,7],"CR01","顾客反馈可颂有异味"),
        ("D02","西店","west",[12,35,6,9],"CK02","顾客反馈曲奇有异味"),
    ]:
        doc = warehouse.call("/shipments", {"requestId": key(number), "storeId": stores[store],
                 "lines": lines(zip(("CR01","CK02","CA03","CA04"), quantities))})["documentNo"]
        shop = Client(user)
        matches = shop.call("/complaints/matches?" + urlencode({"lotNo": lot(batch)}))
        line = next(row for row in matches if row["documentNo"] == doc)
        existing = next((row for row in shop.call("/complaints") if row["lotNo"] == lot(batch)
                         and row["description"] == note and row["shipLineId"] == line["shipLineId"]), None)
        complaints.append(existing or shop.call("/complaints", {"lotNo":lot(batch), "shipLineId":line["shipLineId"],
                                                                 "description":note}))
    investigation = qc.call("/investigations", {"complaintAId": complaints[0]["id"], "complaintBId": complaints[1]["id"]})
    lots = {}
    for code in ("CR01", "CK02", "B17", "F03", "CA03", "CA04"):
        [stored] = warehouse.call("/lots?" + urlencode({"lotNo": lot(code)}))
        lots[code] = stored["lotNo"]
    return {"prefix": prefix, "investigationId": investigation["id"], "lots": lots, "complaints": complaints}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--prefix", default="")
    print(json.dumps(prepare(parser.parse_args().prefix), ensure_ascii=False, indent=2))
