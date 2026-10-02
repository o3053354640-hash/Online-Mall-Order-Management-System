# -*- coding: utf-8 -*-
"""缺陷修复复测脚本：缺陷1(超时任务误取消) 缺陷2(登录锁定被回滚) 缺陷3(失败重付500) 缺陷4(幂等并发500) K1(并发抢购)
用法：python verify_fixes.py（需后端 8080、MySQL 容器 shop-mysql）
"""
import hashlib, hmac, json, subprocess, threading, time, uuid
import urllib.parse, urllib.request, urllib.error

BASE = "http://127.0.0.1:8080"
SECRET = "shop-dev-pay-callback-secret"
RUN_TAG = uuid.uuid4().hex[:6]  # SKU 编码按运行隔离，脚本可重复执行
OUT_LOCK = threading.Lock()
RESULTS = []


def emit(line):
    with OUT_LOCK:
        print(line, flush=True)


def check(cid, name, ok, evidence=""):
    RESULTS.append((cid, "PASS" if ok else "FAIL"))
    ev = (" | " + str(evidence)[:160]) if evidence else ""
    emit("%s %s %s%s" % ("PASS" if ok else "FAIL", cid, name, ev))


def req(method, path, body=None, token=None):
    path = urllib.parse.quote(path, safe="/:?&=#%+@,;*-._~()!$'[]")
    data = json.dumps(body).encode("utf-8") if body is not None else None
    r = urllib.request.Request(BASE + path, data=data, method=method)
    r.add_header("Content-Type", "application/json")
    if token:
        r.add_header("Authorization", "Bearer " + token)
    try:
        with urllib.request.urlopen(r, timeout=30) as resp:
            return resp.status, json.loads(resp.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        payload = e.read()
        try:
            return e.code, json.loads(payload.decode("utf-8"))
        except Exception:
            return e.code, payload
    except Exception as e:
        # 客户端超时/断连不得杀死工作线程，返回哨兵由调用方决定重试或停止
        return None, {"message": "%s: %s" % (type(e).__name__, e)}


def db(sql):
    out = subprocess.run(
        ["docker", "exec", "shop-mysql", "mysql", "-uroot", "-pRoot@123456",
         "shop_order", "-N", "-B", "-e", sql],
        capture_output=True, text=True, encoding="utf-8", errors="replace", timeout=60)
    return out.stdout.strip()


def login(u, p):
    st, r = req("POST", "/api/auth/login", {"username": u, "password": p})
    return (r.get("data") or {}).get("token") if isinstance(r, dict) and r.get("code") == 0 else None


def sign(params, secret=SECRET):
    s = "&".join(k + "=" + str(v) for k, v in sorted(params.items()) if v is not None and k != "sign")
    return hmac.new(secret.encode(), s.encode(), hashlib.sha256).hexdigest()


def callback(pay_no, order_no, success):
    p = {"orderNo": order_no, "payNo": pay_no, "result": "SUCCESS" if success else "FAIL",
         "timestamp": str(int(time.time() * 1000)),
         "tradeNo": "MOCK" + uuid.uuid4().hex[:20] if success else "",
         "failReason": "" if success else "余额不足"}
    p["sign"] = sign(p)
    return req("POST", "/api/pay/callback", p)


def pay_create(order_no, token):
    st, r = req("POST", "/api/pay/orders/%s" % order_no, {"channel": "MOCK_WECHAT"}, token=token)
    return r.get("code"), (r.get("data") or {})


def clear_cart(token):
    st, r = req("GET", "/api/cart/items", token=token)
    for it in (r.get("data") or []):
        req("DELETE", "/api/cart/items/%s" % it["id"], token=token)


def make_order(token, address_id, request_id=None, remark="复测单"):
    body = {"addressId": address_id, "remark": remark}
    if request_id:
        body["requestId"] = request_id
    st, r = req("POST", "/api/orders", body, token=token)
    return r.get("code"), (r.get("data") or {})


def order_status(order_no, token):
    st, r = req("GET", "/api/orders/%s" % order_no, token=token)
    return (r.get("data") or {})


def new_product(token, name, sku_code, price, stock):
    st, r = req("POST", "/api/products", {"categoryId": 1, "name": name,
                                          "mainImage": "/static/img/p1.png", "detail": "<p>复测</p>",
                                          "skus": [{"skuCode": sku_code, "specJson": "{}",
                                                    "image": "/static/img/p1.png",
                                                    "price": price, "stock": stock}]}, token=token)
    pid = (r.get("data") or {}).get("id")
    req("PUT", "/api/products/%s/status" % pid, {"status": "ON_SALE"}, token=token)
    st, r = req("GET", "/api/products/%s" % pid, token=token)
    return pid, ((r.get("data") or {}).get("skus") or [])[0]


def main():
    u1, u2, mg = login("user01", "User@123"), login("user02", "User@123"), login("merchant", "Merchant@123")
    if not (u1 and u2 and mg):
        emit("FATAL 登录失败，终止复测")
        return

    st, r = req("POST", "/api/addresses", {"receiver": "张三", "phone": "13800000001",
                                           "province": "广东省", "city": "深圳市", "district": "南山区",
                                           "detail": "科技园 1 号楼 801", "isDefault": 1}, token=u1)
    ADDR = (r.get("data") or {}).get("id")

    # ---------- V2 缺陷2：登录连续失败锁定 ----------
    codes = []
    for _ in range(5):
        st, r = req("POST", "/api/auth/login", {"username": "user02", "password": "bad-pass"})
        codes.append(r.get("code") if isinstance(r, dict) else st)
    st, r = req("POST", "/api/auth/login", {"username": "user02", "password": "User@123"})
    locked = isinstance(r, dict) and r.get("code") == 423
    check("V2", "连续5次失败后第6次正确密码返回423锁定", locked,
          "5次错误码=%s 第6次code=%s" % (codes, r.get("code") if isinstance(r, dict) else r))
    db("UPDATE `user` SET failed_count=0, locked_until=NULL WHERE username='user02'")
    ok = bool(login("user02", "User@123"))
    check("V2b", "解锁后 user02 可正常登录", ok)

    # 公共商品：缺陷1/3/4 共用一个 50 库存商品
    P1, SKU1 = new_product(mg, "复测-缺陷修复-%s" % RUN_TAG, "VF-%s" % RUN_TAG, 9.9, 50)

    # ---------- V3 缺陷3：失败回调后重新支付 ----------
    clear_cart(u1)
    req("POST", "/api/cart/items", {"skuId": SKU1["id"], "quantity": 1}, token=u1)
    code, d = make_order(u1, ADDR, remark="复测-缺陷3")
    O2 = d.get("orderNo")
    c, pay1 = pay_create(O2, u1)
    st, r = callback(pay1["payNo"], O2, False)
    cb_ok = isinstance(r, dict) and r.get("code") == 0
    c2, pay2 = pay_create(O2, u1)
    check("V3", "支付失败回调后重新发起支付成功且生成新支付单号",
          cb_ok and c2 == 0 and pay2.get("payNo") and pay2.get("payNo") != pay1.get("payNo"),
          "回调=%s 重付code=%s payNo1=%s payNo2=%s" % (
              r.get("code") if isinstance(r, dict) else r, c2, pay1.get("payNo"), pay2.get("payNo")))

    # ---------- V4 缺陷4：同 requestId 并发下单幂等 ----------
    clear_cart(u1)
    req("POST", "/api/cart/items", {"skuId": SKU1["id"], "quantity": 1}, token=u1)
    rid = "V4-" + uuid.uuid4().hex
    barrier = threading.Barrier(5)
    outs = []
    olock = threading.Lock()

    def worker():
        barrier.wait()
        c, d = make_order(u1, ADDR, request_id=rid, remark="复测-缺陷4")
        with olock:
            outs.append((c, d.get("orderNo"), d.get("duplicated")))

    tl = [threading.Thread(target=worker) for _ in range(5)]
    [t.start() for t in tl]
    [t.join() for t in tl]
    all_ok = all(c == 0 for c, _, _ in outs)
    same_order = len(set(no for _, no, _ in outs)) == 1
    dup_cnt = sum(1 for _, _, dp in outs if dp)
    check("V4", "同 requestId 并发5笔全部成功且返回同一订单", all_ok and same_order and dup_cnt == 4,
          "结果=%s" % (outs,))
    locked_stock = db("SELECT locked_stock FROM product_sku WHERE id=%s" % SKU1["id"])
    occupied = db("SELECT COALESCE(SUM(oi.quantity),0) FROM order_item oi "
                  "JOIN orders o ON o.order_no=oi.order_no "
                  "WHERE oi.sku_id=%s AND o.status <> 'CANCELLED'" % SKU1["id"])
    check("V4b", "预占库存与未取消订单明细一致(locked==occupied)", bool(occupied) and locked_stock == occupied,
          "locked=%s occupied=%s（含 V3 遗留待支付单，原断言 locked=1 设计有误）" % (locked_stock, occupied))

    # ---------- V1 缺陷1：超时任务不再误取消 ----------
    clear_cart(u1)
    req("POST", "/api/cart/items", {"skuId": SKU1["id"], "quantity": 1}, token=u1)
    code, d = make_order(u1, ADDR, remark="复测-缺陷1")
    O1 = d.get("orderNo")
    emit("  订单 %s 已创建，等待 90s 跨越至少一个超时任务调度周期..." % O1)
    time.sleep(90)
    st_now = order_status(O1, u1).get("status")
    check("V1a", "新建待支付订单存活超过一个调度周期(不再被误取消)", st_now == "PENDING_PAYMENT",
          "90s后状态=%s" % st_now)
    db("UPDATE orders SET created_at = DATE_SUB(NOW(), INTERVAL 31 MINUTE) WHERE order_no='%s'" % O1)
    cancelled = False
    deadline = time.time() + 110
    while time.time() < deadline and not cancelled:
        time.sleep(10)
        cancelled = order_status(O1, u1).get("status") == "CANCELLED"
    reason = order_status(O1, u1).get("cancelReason")
    check("V1b", "回拨31分钟后自动取消仍生效", cancelled and "超时" in str(reason),
          "状态=%s cancelReason=%s" % (order_status(O1, u1).get("status"), reason))

    # ---------- K1 并发抢购复测（10 线程抢 10 件） ----------
    PK, SKUK = new_product(mg, "复测-K1抢购-%s" % RUN_TAG, "VFK1-%s" % RUN_TAG, 1.0, 10)
    clear_cart(u1)
    req("POST", "/api/cart/items", {"skuId": SKUK["id"], "quantity": 1}, token=u1)
    success = []
    stop = threading.Event()
    slock = threading.Lock()

    def buyer():
        while not stop.is_set():
            st, r = req("GET", "/api/cart/items", token=u1)
            items = r.get("data") or []
            if not any(i.get("skuId") == SKUK["id"] for i in items):
                req("POST", "/api/cart/items", {"skuId": SKUK["id"], "quantity": 1}, token=u1)
            code, d = make_order(u1, ADDR, request_id="K1-" + uuid.uuid4().hex, remark="复测-K1")
            if code == 0:
                with slock:
                    success.append(d.get("orderNo"))
            elif isinstance(d, dict) and "库存" in str(d.get("message", "")):
                stop.set()
                break
            elif isinstance(d, dict) and "请先勾选" in str(d.get("message", "")):
                # 库存耗尽后加购失败、购物车为空，等价于售罄信号，直接停止而非空转到 deadline
                stop.set()
                break
            else:
                time.sleep(0.05)

    t0 = time.time()
    tl = [threading.Thread(target=buyer) for _ in range(10)]
    [t.start() for t in tl]
    deadline = time.time() + 90
    while time.time() < deadline and not stop.is_set():
        time.sleep(0.5)
    stop.set()
    [t.join(timeout=5) for t in tl]
    elapsed = time.time() - t0
    row = db("SELECT CONCAT(stock,',',locked_stock) FROM product_sku WHERE id=%s" % SKUK["id"]).split(",")
    stock, locked = int(row[0]), int(row[1])
    check("K1", "10线程抢10件无超卖且locked=成交数",
          len(success) >= 1 and len(success) <= 10 and locked == len(success) and stock == 10,
          "orders=%d stock=%d locked=%d 耗时=%.1fs" % (len(success), stock, locked, elapsed))
    for no in success:
        req("PUT", "/api/orders/%s/cancel" % no, token=u1)
    row = db("SELECT CONCAT(stock,',',locked_stock) FROM product_sku WHERE id=%s" % SKUK["id"])
    check("K1b", "全部取消后 stock/locked 还原 10,0", row == "10,0", "stock,locked=%s" % row)
    req("PUT", "/api/products/%s/status" % PK, {"status": "OFF_SALE"}, token=mg)

    p = sum(1 for _, s in RESULTS if s == "PASS")
    emit("==== 复测完成：%d/%d 通过 ====" % (p, len(RESULTS)))


if __name__ == "__main__":
    main()
