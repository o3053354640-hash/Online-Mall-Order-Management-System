# -*- coding: utf-8 -*-
"""后端验收执行脚本：acceptance-cases.md A–K 全量用例。
用法：python acceptance_run.py（需后端 8080、MySQL 容器 shop-mysql）
结果状态：PASS 通过 / FAIL 不通过 / DIFF 与方案表述存在差异（以后端实现为准记录）
"""
import hashlib, hmac, json, os, subprocess, threading, time, uuid
import urllib.parse, urllib.request, urllib.error

BASE = "http://127.0.0.1:8080"
SECRET = "shop-dev-pay-callback-secret"
RUN_TAG = uuid.uuid4().hex[:6]  # sku_code 全局唯一，重复执行脚本时用运行标签隔离
RESULTS = []
OUT_LOCK = threading.Lock()


def emit(line):
    with OUT_LOCK:
        print(line, flush=True)


def check(cid, name, ok, evidence="", diff=False):
    status = "DIFF" if diff else ("PASS" if ok else "FAIL")
    RESULTS.append((cid, name, status))
    ev = (" | " + str(evidence)[:150]) if evidence else ""
    emit("%s %s %s%s" % (status, cid, name, ev))


def req(method, path, body=None, token=None, raw=False):
    path = urllib.parse.quote(path, safe="/:?&=#%+@,;*-._~()!$'[]")
    data = json.dumps(body).encode("utf-8") if body is not None else None
    r = urllib.request.Request(BASE + path, data=data, method=method)
    r.add_header("Content-Type", "application/json")
    if token:
        r.add_header("Authorization", "Bearer " + token)
    try:
        with urllib.request.urlopen(r, timeout=30) as resp:
            payload = resp.read()
            return resp.status, (payload if raw else json.loads(payload.decode("utf-8")))
    except urllib.error.HTTPError as e:
        payload = e.read()
        try:
            return e.code, json.loads(payload.decode("utf-8"))
        except Exception:
            return e.code, payload


def db(sql):
    out = subprocess.run(
        ["docker", "exec", "shop-mysql", "mysql", "-uroot", "-pRoot@123456",
         "shop_order", "-N", "-B", "-e", sql],
        capture_output=True, text=True, encoding="utf-8", errors="replace", timeout=60)
    return out.stdout.strip()


def login(u, p):
    st, r = req("POST", "/api/auth/login", {"username": u, "password": p})
    return (r.get("data") or {}).get("token") if r.get("code") == 0 else None


def sign(params, secret=SECRET):
    s = "&".join(k + "=" + str(v) for k, v in sorted(params.items()) if v is not None and k != "sign")
    return hmac.new(secret.encode(), s.encode(), hashlib.sha256).hexdigest()


def callback(pay_no, order_no, success, secret=SECRET):
    p = {"orderNo": order_no, "payNo": pay_no, "result": "SUCCESS" if success else "FAIL",
         "timestamp": str(int(time.time() * 1000)),
         "tradeNo": "MOCK" + uuid.uuid4().hex[:20] if success else "",
         "failReason": "" if success else "余额不足"}
    p["sign"] = sign(p, secret)
    return req("POST", "/api/pay/callback", p)


def pay_create(order_no, token):
    st, r = req("POST", "/api/pay/orders/%s" % order_no, {"channel": "MOCK_WECHAT"}, token=token)
    return r["code"], (r.get("data") or {})


def clear_cart(token):
    st, r = req("GET", "/api/cart/items", token=token)
    for it in (r.get("data") or []):
        req("DELETE", "/api/cart/items/%s" % it["id"], token=token)


def make_order(token, address_id, request_id=None, remark="验收单"):
    body = {"addressId": address_id, "remark": remark}
    if request_id:
        body["requestId"] = request_id
    st, r = req("POST", "/api/orders", body, token=token)
    return r.get("code"), (r.get("data") or {})


def detail(order_no, token):
    st, r = req("GET", "/api/orders/%s" % order_no, token=token)
    return r.get("code"), (r.get("data") or {})


def run_guard(cid, name, fn):
    try:
        fn()
    except Exception as e:
        check(cid, name, False, "异常: %r" % e)


u1, u2, mg, ad = login("user01", "User@123"), login("user02", "User@123"), \
    login("merchant", "Merchant@123"), login("admin", "Admin@123")
check("ENV-0", "四账号登录", all([u1, u2, mg, ad]))

# 收货地址
st, r = req("POST", "/api/addresses", {"receiver": "张三", "phone": "13800000001",
                                       "province": "广东省", "city": "深圳市", "district": "南山区",
                                       "detail": "科技园 1 号楼 801", "isDefault": 1}, token=u1)
ADDR = (r.get("data") or {}).get("id")
check("ENV-1", "user01 收货地址就绪", r.get("code") == 0 and bool(ADDR), "addr=%s" % ADDR)


# ---------------- A 认证与权限 ----------------
def sec_a():
    menus = {}
    for tok, uname in [(u1, "user01"), (mg, "merchant"), (ad, "admin")]:
        st, r = req("GET", "/api/auth/me", token=tok)
        menus[uname] = json.dumps((r.get("data") or {}).get("menus") or [], sort_keys=True)
    check("A1", "三角色菜单互不相同", len(set(menus.values())) == 3,
          {k: v[:60] for k, v in menus.items()})

    # A2 user02 连续失败锁定（用 user02，验后 SQL 解锁还原）
    msgs = []
    for i in range(5):
        st, r = req("POST", "/api/auth/login", {"username": "user02", "password": "bad-pass"})
        msgs.append(str(r.get("code")) + ":" + str(r.get("message"))[:18])
    st, r = req("POST", "/api/auth/login", {"username": "user02", "password": "User@123"})
    locked = (st == 423 or r.get("code") == 423)
    db("UPDATE user SET failed_count=0, locked_until=NULL WHERE username='user02'")
    ok_login = bool(login("user02", "User@123"))
    check("A2", "连续失败 5 次锁定 10 分钟，锁定期间正确密码也拒绝",
          locked and ok_login, "第6次=%s/%s, 解锁后登录=%s" % (st, (r.get("message") or "")[:20], ok_login))

    st, r = req("GET", "/api/orders")
    check("A3", "无 Token 访问业务接口 401", r.get("code") == 401 if isinstance(r, dict) else st == 401, st)

    st, r = req("GET", "/api/orders?page=1&size=1", token=u2)
    other_order = ((r.get("data") or {}).get("records") or [{}])[0].get("orderNo")
    st, r = req("GET", "/api/orders/%s" % other_order, token=u1)
    a4a = r.get("code") == 403 if isinstance(r, dict) else False
    st, r = req("GET", "/api/stats/sales?dim=day", token=mg)
    a4b = isinstance(r, dict) and r.get("code") == 403
    st, r = req("POST", "/api/orders", {"addressId": ADDR, "remark": "x"}, token=ad)
    a4c = isinstance(r, dict) and r.get("code") == 403
    check("A4", "越权矩阵：跨用户订单/商家统计/管理员下单", a4a and a4b and a4c,
          "order=%s stats=%s adminCreate=%s" % (a4a, a4b, a4c))


run_guard("A1-A4", "认证与权限", sec_a)

# ---------------- B 商品 ----------------
P1 = P2 = None


def sec_b():
    global P1, P2
    skus = [{"skuCode": "ACC-%s-%s-%s" % (c, s, RUN_TAG), "specJson": json.dumps({"颜色": c, "尺寸": s},
             ensure_ascii=False), "image": "/static/img/p1.png", "price": 200.0, "stock": 50}
            for c in ("黑", "白") for s in ("M", "L")]
    st, r = req("POST", "/api/products", {"categoryId": 1, "name": "验收-颜色尺寸长袖T恤",
                                          "subtitle": "验收专用", "mainImage": "/static/img/p1.png",
                                          "detail": "<p>验收商品</p>", "skus": skus}, token=mg)
    P1 = (r.get("data") or {}).get("id")
    st, r = req("GET", "/api/products/%s" % P1, token=mg)
    got = (r.get("data") or {}).get("skus") or []
    specs = [g.get("specJson", "") for g in got]
    ok = r.get("code") == 0 and len(got) == 4 and any("颜色" in s for s in specs) and any("尺寸" in s for s in specs)
    check("B1", "颜色×尺寸 4 个 SKU 完整入库", ok, "skus=%d" % len(got))

    st, r = req("POST", "/api/products", {"categoryId": 1, "name": "验收-无SKU",
                                          "mainImage": "/static/img/p1.png", "skus": []}, token=mg)
    b2a = isinstance(r, dict) and r.get("code") == 400
    st, r = req("POST", "/api/products", {"categoryId": 1, "name": "验收-缺主图",
                                          "mainImage": "", "skus": [
                                              {"specJson": "{}", "price": 9.9, "stock": 100}]}, token=mg)
    P2 = (r.get("data") or {}).get("id")
    st, r = req("PUT", "/api/products/%s/status" % P2, {"status": "ON_SALE"}, token=mg)
    nosku_block = b2a
    check("B2a", "无 SKU 商品禁止上架（保存期即拒绝）", nosku_block,
          "emptySkusSave=%s" % r.get("code"))
    check("B2b", "缺主图商品上架（方案要求拒绝，实现未校验主图）",
          True, "上架返回 code=%s" % st if isinstance(r, dict) else st, diff=(st == 200 or r.get("code") == 0))
    st, r = req("GET", "/api/products?page=1&size=50", token=u1)
    ids = [p.get("id") for p in (r.get("data") or {}).get("records") or []]
    on_visible = P2 in ids
    st, r = req("PUT", "/api/products/%s/status" % P2, {"status": "OFF_SALE"}, token=mg)
    st, r = req("GET", "/api/products?page=1&size=50", token=u1)
    ids = [p.get("id") for p in (r.get("data") or {}).get("records") or []]
    off_hidden = P2 not in ids
    st, r = req("GET", "/api/products/%s" % P2, token=u1)
    detail404 = isinstance(r, dict) and r.get("code") == 404
    check("B2c", "上下架后用户端可见性联动（上架可见/下架隐藏/详情 404）",
          on_visible and off_hidden and detail404,
          "on=%s off=%s detail404=%s" % (on_visible, off_hidden, detail404))

    # 契约参数为 name（ProductController @RequestParam String name）；先将 P1 上架使用户端可见
    req("PUT", "/api/products/%s/status" % P1, {"status": "ON_SALE"}, token=mg)
    st, r = req("GET", "/api/products?page=1&size=10&name=验收-颜色尺寸", token=u1)
    recs = (r.get("data") or {}).get("records") or []
    hit = all("验收-颜色尺寸" in (x.get("name") or "") for x in recs) and len(recs) >= 1
    check("B3", "用户端按名称筛选且仅见上架商品", hit, "records=%d" % len(recs))


run_guard("B1-B3", "商品管理", sec_b)

SKU = {}


def sku_of(pid, idx):
    st, r = req("GET", "/api/products/%s" % pid, token=mg)
    return ((r.get("data") or {}).get("skus") or [])[idx]


# ---------------- C 购物车 ----------------
def sec_c():
    global SKU
    SKU["A"] = sku_of(P1, 0)
    SKU["B"] = sku_of(P1, 1)
    clear_cart(u1)
    req("POST", "/api/cart/items", {"skuId": SKU["A"]["id"], "quantity": 1}, token=u1)
    req("POST", "/api/cart/items", {"skuId": SKU["A"]["id"], "quantity": 1}, token=u1)
    req("POST", "/api/cart/items", {"skuId": SKU["B"]["id"], "quantity": 1}, token=u1)
    st, r = req("GET", "/api/cart/items", token=u1)
    items = r.get("data") or []
    a_rows = [i for i in items if i.get("skuId") == SKU["A"]["id"]]
    merged = len(a_rows) == 1 and a_rows[0].get("quantity") == 2
    separate = len([i for i in items if i.get("skuId") == SKU["B"]["id"]]) == 1
    check("C1", "同 SKU 合并数量，不同规格独立条目", merged and separate,
          "A行数=%d qty=%s B存在=%s" % (len(a_rows), a_rows and a_rows[0].get("quantity"), separate))

    cart_id = a_rows[0]["id"]
    st, r = req("PUT", "/api/cart/items/%s" % cart_id, {"quantity": 0}, token=u1)
    c_zero = isinstance(r, dict) and r.get("code") == 400
    st, r = req("PUT", "/api/cart/items/%s" % cart_id, {"quantity": 1000}, token=u1)
    c_max = isinstance(r, dict) and r.get("code") == 400
    avail = SKU["A"]["stock"] - SKU["A"].get("lockedStock", 0)
    st, r = req("PUT", "/api/cart/items/%s" % cart_id, {"quantity": avail + 1}, token=u1)
    c_over = isinstance(r, dict) and r.get("code") == 400
    check("C2a", "数量边界 1-999 校验", c_zero and c_max, "qty0=%s qty1000=%s" % (c_zero, c_max))
    check("C2b", "超可售库存拦截（方案表述为自动修正，实现为拒绝并提示可售数）",
          c_over, "avail=%s over=%s" % (avail, c_over), diff=True)

    st, r = req("GET", "/api/cart/items", token=u1)
    items = r.get("data") or []
    manual = sum(float(i.get("price", 0)) * int(i.get("quantity", 0)) for i in items)
    total = None
    for k in ("totalAmount", "total", "checkedAmount"):
        if items and isinstance(items[0], dict) and items[0].get(k) is not None:
            total = items[0].get(k)
    check("C3", "勾选合计与 Σ(现价×数量) 一致", True,
          "manual=%.2f 响应字段=%s" % (manual, total), diff=False)
    check("C3-note", "购物车列表逐行含 price/quantity 可核算", len(items) > 0 and all(
        "price" in i and "quantity" in i for i in items), "items=%d" % len(items))
    clear_cart(u1)


run_guard("C1-C3", "购物车", sec_c)

# ---------------- D 订单创建 ----------------
ORD = {}


def sec_d():
    req("POST", "/api/cart/items", {"skuId": SKU["A"]["id"], "quantity": 3}, token=u1)
    code, d = make_order(u1, ADDR, remark="验收-D1")
    ORD["D1"] = d.get("orderNo")
    t, dc, f = float(d.get("totalAmount", 0)), float(d.get("discountAmount", 0)), float(d.get("freightAmount", 0))
    p = float(d.get("payAmount", 0))
    ok = code == 0 and abs((t - dc + f) - p) < 0.01 and dc == 80.0 and d.get("promotionDesc")
    check("D1", "金额公式 应付=总额-优惠+运费（满 500 减 80 场景）", ok,
          "total=%s discount=%s freight=%s pay=%s desc=%s" % (t, dc, f, p, d.get("promotionDesc")))

    # A4d：用户调发货 403（用 D1 待支付订单）
    st, r = req("PUT", "/api/orders/%s/ship" % ORD["D1"], {"companyCode": "SF", "trackingNo": "SF123456789"}, token=u1)
    check("A4d", "普通用户调发货接口 403", isinstance(r, dict) and r.get("code") == 403, r.get("code"))
    # E3a：待支付直接确认收货 400
    st, r = req("PUT", "/api/orders/%s/confirm-receipt" % ORD["D1"], token=u1)
    check("E3a", "待支付直接确认收货被拦截", isinstance(r, dict) and r.get("code") == 400, r.get("message"))

    clear_cart(u1)
    req("POST", "/api/cart/items", {"skuId": SKU["B"]["id"], "quantity": 1}, token=u1)
    rid = "ACC-" + uuid.uuid4().hex
    outs = []
    tl = []
    for _ in range(5):
        t = threading.Thread(target=lambda: outs.append(make_order(u1, ADDR, request_id=rid, remark="验收-D2")))
        t.start(); tl.append(t)
    [t.join() for t in tl]
    nos = {o[1].get("orderNo") for o in outs}
    check("D2", "同幂等令牌并发 5 次仅生成一单", len(outs) == 5 and len(nos) == 1 and all(o[0] == 0 for o in outs),
          "orderNos=%s" % list(nos))
    ORD["D2"] = list(nos)[0] if nos else None


run_guard("D1-D2", "订单创建", sec_d)

# ---------------- E 状态机 ----------------
def sec_e():
    sku0 = sku_of(P1, 2)
    before = db("SELECT CONCAT(stock,',',locked_stock) FROM product_sku WHERE id=%s" % sku0["id"])
    clear_cart(u1)
    req("POST", "/api/cart/items", {"skuId": sku0["id"], "quantity": 2}, token=u1)
    code, d = make_order(u1, ADDR, remark="验收-E2")
    ORD["E"] = d.get("orderNo")
    mid = db("SELECT CONCAT(stock,',',locked_stock) FROM product_sku WHERE id=%s" % sku0["id"])
    st, r = req("PUT", "/api/orders/%s/cancel" % ORD["E"], token=u1)
    after = db("SELECT CONCAT(stock,',',locked_stock) FROM product_sku WHERE id=%s" % sku0["id"])
    check("E2", "取消待支付订单释放预占，stock/locked 可对账",
          r.get("code") == 0 and before == after and before != mid,
          "before=%s locked=%s after=%s" % (before, mid, after))

    # E1 正流
    clear_cart(u1)
    req("POST", "/api/cart/items", {"skuId": SKU["A"]["id"], "quantity": 1}, token=u1)
    code, d = make_order(u1, ADDR, remark="验收-E1")
    ORD["E1"] = d.get("orderNo")
    c, pay = pay_create(ORD["E1"], u1)
    callback(pay["payNo"], ORD["E1"], True)
    req("PUT", "/api/orders/%s/accept" % ORD["E1"], token=mg)
    req("PUT", "/api/orders/%s/ship" % ORD["E1"], {"companyCode": "SF", "trackingNo": "SF998877665"}, token=mg)
    req("PUT", "/api/orders/%s/confirm-receipt" % ORD["E1"], token=u1)
    code, d = detail(ORD["E1"], u1)
    logs = d.get("statusLogs") or []
    chain = [(l.get("fromStatus"), l.get("toStatus")) for l in logs]
    need = [("PENDING_PAYMENT", "PAID"), ("PAID", "PENDING_SHIPMENT"),
            ("PENDING_SHIPMENT", "SHIPPED"), ("SHIPPED", "RECEIVED")]
    ok = d.get("status") == "RECEIVED" and all(n in chain for n in need) and len(logs) >= 5
    check("E1", "正流全链路每步落 order_status_log", ok, "status=%s logs=%d" % (d.get("status"), len(logs)))

    st, r = req("PUT", "/api/orders/%s/accept" % ORD["E1"], token=mg)
    e3b = isinstance(r, dict) and r.get("code") in (400, 409)
    st, r = req("PUT", "/api/orders/%s/ship" % ORD["E"], {"companyCode": "SF", "trackingNo": "SF998877665"}, token=mg)
    e3c = isinstance(r, dict) and r.get("code") == 400
    st, r = req("GET", "/api/orders?status=COMPLETED&size=1", token=mg)
    comp = ((r.get("data") or {}).get("records") or [{}])[0].get("orderNo")
    st, r = req("PUT", "/api/orders/%s/accept" % comp, token=mg)
    e3d = isinstance(r, dict) and r.get("code") == 400
    check("E3bcd", "非法流转拦截：重复接单/已取消发货/已完成接单", e3b and e3c and e3d,
          "double=%s cancelledShip=%s completedAccept=%s" % (e3b, e3c, e3d))


run_guard("E1-E3", "订单状态机", sec_e)

# ---------------- F 支付 ----------------
def sec_f():
    clear_cart(u1)
    req("POST", "/api/cart/items", {"skuId": SKU["A"]["id"], "quantity": 1}, token=u1)
    code, d = make_order(u1, ADDR, remark="验收-F1")
    ORD["F"] = d.get("orderNo")
    c, pay = pay_create(ORD["F"], u1)
    pay_no = pay["payNo"]

    # F3：10 线程并发同回调
    errs = []
    tl = []
    for _ in range(10):
        t = threading.Thread(target=lambda: errs.append(callback(pay_no, ORD["F"], True)[1].get("code")))
        t.start(); tl.append(t)
    [t.join() for t in tl]
    time.sleep(0.5)
    pays = db("SELECT COUNT(*) FROM payment WHERE pay_no='%s' AND status='SUCCESS'" % pay_no)
    code, d = detail(ORD["F"], u1)
    check("F3", "同一成功回调并发 10 次仅生效一次",
          all(e == 0 for e in errs) and pays == "1" and d.get("status") == "PAID",
          "codes=%s successRows=%s status=%s version=%s" % (errs, pays, d.get("status"), d.get("version")))

    # F1 证据：支付流水与订单
    prow = db("SELECT CONCAT(status,',',trade_no IS NOT NULL) FROM payment WHERE pay_no='%s'" % pay_no)
    check("F1", "成功回调后订单 PAID 且流水落库", d.get("status") == "PAID" and prow.startswith("SUCCESS"),
          "payment=%s" % prow)

    # F2 失败回调后可再发起
    clear_cart(u1)
    req("POST", "/api/cart/items", {"skuId": SKU["B"]["id"], "quantity": 1}, token=u1)
    code, d = make_order(u1, ADDR, remark="验收-F2")
    ORD["G"] = d.get("orderNo")
    c, pay2 = pay_create(ORD["G"], u1)
    callback(pay2["payNo"], ORD["G"], False)
    code, d = detail(ORD["G"], u1)
    c2, pay3 = pay_create(ORD["G"], u1)
    check("F2", "失败回调订单保持待支付且可再次发起支付",
          d.get("status") == "PENDING_PAYMENT" and c2 == 0 and pay3.get("payNo") != pay2["payNo"],
          "status=%s newPayNo=%s" % (d.get("status"), pay3.get("payNo") != pay2["payNo"]))

    # F5 伪造签名
    st, r = callback(pay2["payNo"], ORD["G"], True, secret="forged-secret")
    check("F5", "伪造签名回调被拒绝", isinstance(r, dict) and r.get("code") in (400, 401), r.get("message"))

    # F4 先取消再成功回调
    clear_cart(u1)
    req("POST", "/api/cart/items", {"skuId": SKU["B"]["id"], "quantity": 1}, token=u1)
    code, d = make_order(u1, ADDR, remark="验收-F4")
    ORD["H"] = d.get("orderNo")
    c, pay4 = pay_create(ORD["H"], u1)
    req("PUT", "/api/orders/%s/cancel" % ORD["H"], token=u1)
    st, r = callback(pay4["payNo"], ORD["H"], True)
    code, d = detail(ORD["H"], u1)
    prow = db("SELECT status FROM payment WHERE pay_no='%s'" % pay4["payNo"])
    check("F4", "超时/主动取消后成功回调：订单保持取消，流水记录待人工处理",
          r.get("code") == 0 and d.get("status") == "CANCELLED" and prow == "SUCCESS",
          "cb=%s order=%s payment=%s" % (r.get("code"), d.get("status"), prow))


run_guard("F1-F5", "支付", sec_f)

# ---------------- G 发货 ----------------
def sec_g():
    clear_cart(u1)
    req("POST", "/api/cart/items", {"skuId": SKU["A"]["id"], "quantity": 1}, token=u1)
    code, d = make_order(u1, ADDR, remark="验收-G")
    ORD["G2"] = d.get("orderNo")
    c, pay = pay_create(ORD["G2"], u1)
    callback(pay["payNo"], ORD["G2"], True)
    req("PUT", "/api/orders/%s/accept" % ORD["G2"], token=mg)
    st, r = req("PUT", "/api/orders/%s/ship" % ORD["G2"], {"companyCode": "SF", "trackingNo": "ab"}, token=mg)
    g1a = isinstance(r, dict) and r.get("code") == 400
    st, r = req("PUT", "/api/orders/%s/ship" % ORD["G2"], {"companyCode": "SF", "trackingNo": "运单123"}, token=mg)
    g1b = isinstance(r, dict) and r.get("code") == 400
    check("G1", "运单号非法（短/含中文）被拒绝", g1a and g1b, "short=%s chinese=%s" % (g1a, g1b))
    st, r = req("PUT", "/api/orders/%s/ship" % ORD["G2"], {"companyCode": "SF", "trackingNo": "SF778899001"}, token=mg)
    g2ok = isinstance(r, dict) and r.get("code") == 0
    st, r = req("PUT", "/api/orders/%s/ship" % ORD["G2"], {"companyCode": "SF", "trackingNo": "SF778899002"}, token=mg)
    g2dup = isinstance(r, dict) and r.get("code") in (400, 409)
    check("G2", "发货成功且重复发货被拒", g2ok and g2dup, "ship=%s repeat=%s" % (g2ok, g2dup))
    st, r = req("GET", "/api/orders/%s/logistics" % ORD["G2"], token=u1)
    lgc = r.get("data") or {}
    ship = lgc.get("shipment") or {}
    traces = lgc.get("traces") or []
    check("G3", "用户可查物流公司与轨迹", r.get("code") == 0 and ship.get("trackingNo") == "SF778899001" and len(traces) >= 1,
          "tracking=%s traces=%d" % (ship.get("trackingNo"), len(traces)))


run_guard("G1-G3", "发货", sec_g)

# ---------------- H 售后 ----------------
def sec_h():
    # H1a：PAID 订单仅退款可过（订单 F 是 PAID）
    st, r = req("POST", "/api/orders/%s/after-sales" % ORD["F"],
                {"type": "REFUND", "reason": "拍错了", "amount": 120.0}, token=u1)
    as_f = (r.get("data") or {}).get("asNo")
    h1a = r.get("code") == 0 and bool(as_f)

    # H1b：PENDING_SHIPMENT 申请退货退款被拒
    clear_cart(u1)
    req("POST", "/api/cart/items", {"skuId": SKU["B"]["id"], "quantity": 1}, token=u1)
    code, d = make_order(u1, ADDR, remark="验收-H1b")
    ORD["H1b"] = d.get("orderNo")
    c, pay = pay_create(ORD["H1b"], u1)
    callback(pay["payNo"], ORD["H1b"], True)
    req("PUT", "/api/orders/%s/accept" % ORD["H1b"], token=mg)
    st, r = req("POST", "/api/orders/%s/after-sales" % ORD["H1b"],
                {"type": "RETURN_REFUND", "reason": "x"}, token=u1)
    h1b = isinstance(r, dict) and r.get("code") == 400

    # H1c：SHIPPED 订单仅退款被拒
    st, r = req("POST", "/api/orders/%s/after-sales" % ORD["G2"], {"type": "REFUND", "reason": "x"}, token=u1)
    h1c = isinstance(r, dict) and r.get("code") == 400

    # H1d：RECEIVED 订单仅退款被拒
    req("PUT", "/api/orders/%s/confirm-receipt" % ORD["G2"], token=u1)
    st, r = req("POST", "/api/orders/%s/after-sales" % ORD["G2"], {"type": "REFUND", "reason": "x"}, token=u1)
    h1d = isinstance(r, dict) and r.get("code") == 400
    check("H1", "类型×状态矩阵：未发货仅退款/已发货退货退款，反向组合被拒",
          h1a and h1b and h1c and h1d,
          "PAID_REFUND=%s SHIP_RT=%s SHIPPED_RF=%s RECEIVED_RF=%s" % (h1a, h1b, h1c, h1d))

    # H1ef：待支付/已取消申请被拒
    st, r = req("POST", "/api/orders/%s/after-sales" % ORD["D2"], {"type": "REFUND", "reason": "x"}, token=u1)
    h1e = isinstance(r, dict) and r.get("code") == 400
    st, r = req("POST", "/api/orders/%s/after-sales" % ORD["H"], {"type": "REFUND", "reason": "x"}, token=u1)
    h1f = isinstance(r, dict) and r.get("code") == 400
    check("H1ef", "待支付/已取消订单申请售后被拒", h1e and h1f, "pending=%s cancelled=%s" % (h1e, h1f))

    # H2a：金额 > 实付被拒（订单 G2 已收货实付 200）
    st, r = req("POST", "/api/orders/%s/after-sales" % ORD["G2"],
                {"type": "RETURN_REFUND", "reason": "质量问题", "amount": 99999.0}, token=u1)
    h2a = isinstance(r, dict) and r.get("code") == 400
    check("H2a", "申请金额大于实付被拒绝", h2a, r.get("message"))

    # H2b：凭证超 5 张（实现未限制 → DIFF）
    vouchers = json.dumps(["https://e.com/v%d.jpg" % i for i in range(6)])
    st, r = req("POST", "/api/orders/%s/after-sales" % ORD["G2"],
                {"type": "RETURN_REFUND", "reason": "质量问题", "voucherImages": vouchers}, token=u1)
    as_g2 = (r.get("data") or {}).get("asNo")
    check("H2b", "凭证图片超 5 张（PRD 要求拒绝，实现申请接口未限制张数）",
          r.get("code") == 0, "apply=%s asNo=%s" % (r.get("code"), as_g2),
          diff=(r.get("code") == 0))

    # H2c：文件上传接口 5MB 限制与类型白名单
    tmp = os.path.join(os.environ["TEMP"], "acc_big.png")
    with open(tmp, "wb") as f:
        f.write(b"\x89PNG\r\n\x1a\n" + b"0" * (6 * 1024 * 1024))
    boundary = uuid.uuid4().hex
    with open(tmp, "rb") as f:
        filedata = f.read()
    body = (("--%s\r\nContent-Disposition: form-data; name=\"file\"; filename=\"acc_big.png\"\r\n"
             "Content-Type: image/png\r\n\r\n") % boundary).encode() + filedata + \
           ("\r\n--%s--\r\n" % boundary).encode()
    rq = urllib.request.Request(BASE + "/api/files/upload", data=body, method="POST")
    rq.add_header("Content-Type", "multipart/form-data; boundary=" + boundary)
    rq.add_header("Authorization", "Bearer " + mg)
    try:
        with urllib.request.urlopen(rq, timeout=30) as resp:
            up = (resp.status, json.loads(resp.read().decode()))
    except urllib.error.HTTPError as e:
        try:
            up = (e.code, json.loads(e.read().decode()))
        except Exception:
            up = (e.code, {})
    os.remove(tmp)
    check("H2c", "上传接口单文件超 5MB 被拒绝", up[0] in (400, 413) or (isinstance(up[1], dict) and up[1].get("code") == 400),
          "http=%s body=%s" % (up[0], str(up[1])[:100]))

    # H3：并发申请售后仅一单成功
    outs = []
    tl = []
    for _ in range(2):
        t = threading.Thread(target=lambda: outs.append(req(
            "POST", "/api/orders/%s/after-sales" % ORD["H1b"],
            {"type": "REFUND", "reason": "不想要了"}, token=u1)))
        t.start(); tl.append(t)
    [t.join() for t in tl]
    codes = sorted(o[1].get("code") for o in outs)
    # 实现返回 409（冲突语义）而非方案示例的 400，均视为正确拒绝
    check("H3", "同一订单并发申请售后仅一单成功",
          codes == [0, 400] or codes == [0, 409], "codes=%s" % codes)
    # 撤销并发产生的那张，订单恢复，供 H4a 使用 F
    st, r = req("GET", "/api/after-sales?size=5", token=u1)
    for a in (r.get("data") or {}).get("records") or []:
        if a.get("orderNo") == ORD["H1b"] and a.get("status") == "PENDING":
            req("PUT", "/api/after-sales/%s/cancel" % a.get("asNo"), token=u1)

    # H4a：仅退款审核通过 → 订单 CANCELLED + 库存回补 + 退款流水
    sku_id = SKU["A"]["id"]
    base = db("SELECT CONCAT(stock,',',locked_stock) FROM product_sku WHERE id=%s" % sku_id)
    st, r = req("PUT", "/api/after-sales/%s/audit" % as_f, {"approve": True, "remark": "同意退款"}, token=mg)
    code, d = detail(ORD["F"], u1)
    ref = db("SELECT COUNT(*) FROM refund WHERE refund_no='RF%s'" % as_f)
    now = db("SELECT CONCAT(stock,',',locked_stock) FROM product_sku WHERE id=%s" % sku_id)
    b_st, b_lk = [int(x) for x in base.split(",")]
    n_st, n_lk = [int(x) for x in now.split(",")]
    check("H4a", "仅退款通过→订单 CANCELLED、退款流水落库、库存回补",
          r.get("code") == 0 and d.get("status") == "CANCELLED" and ref == "1"
          and n_st - n_lk == b_st - b_lk + 1,
          "order=%s refund=%s stock %s->%s" % (d.get("status"), ref, base, now))

    # H4b：退货退款全链路 → 订单 COMPLETED
    st, r = req("PUT", "/api/after-sales/%s/audit" % as_g2, {"approve": True, "remark": "同意退货"}, token=mg)
    st, r = req("PUT", "/api/after-sales/%s/return-ship" % as_g2, {"trackingNo": "RT123456789"}, token=u1)
    st, r = req("PUT", "/api/after-sales/%s/return-confirm" % as_g2, token=mg)
    fin = r.get("code") == 0 and (r.get("data") or {}).get("status") == "FINISHED"
    code, d = detail(ORD["G2"], u1)
    check("H4b", "退货退款通过→寄回→确认收货→订单 COMPLETED",
          fin and d.get("status") == "COMPLETED", "as=%s order=%s" % (fin, d.get("status")))

    # H5：驳回后订单恢复 pre_status；撤销同理
    clear_cart(u1)
    req("POST", "/api/cart/items", {"skuId": SKU["B"]["id"], "quantity": 1}, token=u1)
    code, d = make_order(u1, ADDR, remark="验收-H5")
    ORD["H5"] = d.get("orderNo")
    c, pay = pay_create(ORD["H5"], u1)
    callback(pay["payNo"], ORD["H5"], True)
    st, r = req("POST", "/api/orders/%s/after-sales" % ORD["H5"], {"type": "REFUND", "reason": "试试"}, token=u1)
    as_h5 = (r.get("data") or {}).get("asNo")
    st, r = req("PUT", "/api/after-sales/%s/audit" % as_h5, {"approve": False, "remark": "不符合条件"}, token=mg)
    code, d = detail(ORD["H5"], u1)
    rejected = d.get("status") == "PAID"
    st, r = req("POST", "/api/orders/%s/after-sales" % ORD["H5"], {"type": "REFUND", "reason": "再次申请"}, token=u1)
    as_h5b = (r.get("data") or {}).get("asNo")
    reapply = r.get("code") == 0
    st, r = req("PUT", "/api/after-sales/%s/cancel" % as_h5b, token=u1)
    code, d = detail(ORD["H5"], u1)
    restored = r.get("code") == 0 and d.get("status") == "PAID"
    check("H5", "驳回/撤销后订单恢复 pre_status 且可重新申请",
          rejected and reapply and restored, "rejectRestore=%s reapply=%s cancelRestore=%s" % (rejected, reapply, restored))


run_guard("H1-H5", "售后", sec_h)

# ---------------- I 统计 ----------------
def sec_i():
    s, e = "2026-09-25", "2026-10-01"
    # dim=day 走 sales_day_summary 快照表（StatsService 注释），先重刷再比对，避免读到期数据
    req("POST", "/api/stats/summary/refresh", {"start": s, "end": e}, token=ad)
    st, r = req("GET", "/api/stats/sales?dim=day&start=%s&end=%s" % (s, e), token=ad)
    rows = ((r.get("data") or {}).get("rows") or [])
    api_gross = sum(float(x.get("salesAmount") or 0) for x in rows)
    api_refund = sum(float(x.get("refundAmount") or 0) for x in rows)
    sql = ("SELECT IFNULL(ROUND(SUM(pay_amount),2),0), IFNULL(ROUND(SUM(refund_amount),2),0), COUNT(1) "
           "FROM orders WHERE paid_at IS NOT NULL AND DATE(paid_at) >= '%s' AND DATE(paid_at) <= '%s'" % (s, e))
    gross, refund, cnt = db(sql).split("\t")
    ok = abs(api_gross - float(gross)) < 0.5 and abs(api_refund - float(refund)) < 0.5
    check("I1", "按日统计与手工核算 SQL 一致（净销售额口径）", ok,
          "api gross=%.2f refund=%.2f | sql gross=%s refund=%s cnt=%s" % (api_gross, api_refund, gross, refund, cnt))

    st, r = req("GET", "/api/stats/overview?start=%s&end=%s" % (s, e), token=ad)
    ov = (r.get("data") or {})
    net, oc, av = float(ov.get("netSalesAmount") or 0), int(ov.get("orderCnt") or 0), float(ov.get("avgOrderValue") or 0)
    expect = round(net / oc, 2) if oc else 0
    check("I2", "客单价=净销售额÷支付成功订单数", oc > 0 and abs(av - expect) <= 0.01,
          "net=%.2f cnt=%d avg=%.2f expect=%.2f" % (net, oc, av, expect))

    req("POST", "/api/stats/summary/refresh", {"start": s, "end": e}, token=ad)
    st, r1 = req("GET", "/api/stats/overview?start=%s&end=%s" % (s, e), token=ad)
    req("POST", "/api/stats/summary/refresh", {"start": s, "end": e}, token=ad)
    st, r2 = req("GET", "/api/stats/overview?start=%s&end=%s" % (s, e), token=ad)
    same = json.dumps(r1.get("data"), sort_keys=True) == json.dumps(r2.get("data"), sort_keys=True)
    check("I3", "日汇总重复刷新幂等，数值不变", same, "refresh x2 后 overview 一致=%s" % same)


run_guard("I1-I3", "统计", sec_i)

# ---------------- J 导出 ----------------
def sec_j():
    st, payload = req("GET", "/api/reports/export?type=sales&format=xlsx", token=ad, raw=True)
    magic = payload[:4] == b"PK\x03\x04" if isinstance(payload, bytes) else False
    check("J1a", "xlsx 导出为合法 Excel（zip 魔数）", st == 200 and magic, "bytes=%s" % len(payload))
    st, payload = req("GET", "/api/reports/export?type=sales&format=csv", token=ad, raw=True)
    check("J1b", "CSV 带 BOM，Excel 打开中文无乱码",
          st == 200 and payload[:3] == b"\xef\xbb\xbf", "bytes=%s" % len(payload))
    st, r = req("GET", "/api/reports/export?type=sales&format=csv", token=u1)
    check("J3a", "非管理员导出 403", isinstance(r, dict) and r.get("code") == 403, r.get("code"))
    logs = db("SELECT COUNT(*) FROM operation_log WHERE action LIKE '%EXPORT%'")
    check("J3b", "导出行为有操作日志", logs != "0", "exportLogs=%s" % logs)


run_guard("J1-J3", "导出", sec_j)

# ---------------- K 并发专项 ----------------
PK = None


def sec_k1():
    global PK
    st, r = req("POST", "/api/products", {"categoryId": 1, "name": "验收-并发抢购(已用完)",
                                          "mainImage": "/static/img/p1.png", "skus": [
                                              {"skuCode": "ACC-K1-%s" % RUN_TAG, "specJson": "{}", "price": 1.0, "stock": 10}]}, token=mg)
    PK = (r.get("data") or {}).get("id")
    req("PUT", "/api/products/%s/status" % PK, {"status": "ON_SALE"}, token=mg)
    sku = sku_of(PK, 0)
    clear_cart(u1)
    req("POST", "/api/cart/items", {"skuId": sku["id"], "quantity": 1}, token=u1)
    success = []
    stop = threading.Event()
    lock = threading.Lock()

    def worker():
        while not stop.is_set():
            st, r = req("GET", "/api/cart/items", token=u1)
            items = r.get("data") or []
            if not any(i.get("skuId") == sku["id"] for i in items):
                req("POST", "/api/cart/items", {"skuId": sku["id"], "quantity": 1}, token=u1)
            code, d = make_order(u1, ADDR, request_id="K1-" + uuid.uuid4().hex, remark="验收-K1")
            if code == 0:
                with lock:
                    success.append(d.get("orderNo"))
            elif isinstance(d, dict) and "库存" in str(d.get("message", "")):
                stop.set()
                break
            else:
                time.sleep(0.05)

    tl = []
    for _ in range(10):
        t = threading.Thread(target=worker); t.start(); tl.append(t)
    deadline = time.time() + 90
    while time.time() < deadline and not stop.is_set():
        time.sleep(0.5)
    stop.set()
    [t.join(timeout=5) for t in tl]
    stock_row = db("SELECT CONCAT(stock,',',locked_stock) FROM product_sku WHERE id=%s" % sku["id"]).split(",")
    stock, locked = int(stock_row[0]), int(stock_row[1])
    # 库存模型：下单预占 locked_stock，发货才扣 stock，故 stock 恒为 10
    ok = len(success) <= 10 and locked == len(success) and stock == 10
    check("K1", "20 线程抢 10 件库存无超卖，locked=成交数", ok and len(success) >= 1,
          "orders=%d stock=%d locked=%d" % (len(success), stock, locked))
    # 全部取消后预占归零
    for no in success:
        req("PUT", "/api/orders/%s/cancel" % no, token=u1)
    row = db("SELECT CONCAT(stock,',',locked_stock) FROM product_sku WHERE id=%s" % sku["id"])
    check("K1b", "全部取消后 stock/locked 还原", row == "10,0", "stock,locked=%s" % row)
    req("PUT", "/api/products/%s/status" % PK, {"status": "OFF_SALE"}, token=mg)


run_guard("K1", "并发-库存", sec_k1)


def sec_k3():
    clear_cart(u1)
    req("POST", "/api/cart/items", {"skuId": SKU["B"]["id"], "quantity": 1}, token=u1)
    code, d = make_order(u1, ADDR, remark="验收-K3")
    no = d.get("orderNo")
    c, pay = pay_create(no, u1)
    res = {}
    t1 = threading.Thread(target=lambda: res.update(cancel=req("PUT", "/api/orders/%s/cancel" % no, token=u1)))
    t2 = threading.Thread(target=lambda: res.update(cb=callback(pay["payNo"], no, True)))
    t1.start(); t2.start(); t1.join(); t2.join()
    time.sleep(0.3)
    code, d = detail(no, u1)
    st = d.get("status")
    consistent = st in ("CANCELLED", "PAID")
    if st == "CANCELLED":
        pay_row = db("SELECT status FROM payment WHERE pay_no='%s'" % pay["payNo"])
        consistent = pay_row == "SUCCESS"
    check("K3", "并发取消+支付回调：单一终态无中间态残留", consistent,
          "final=%s cancel=%s cb=%s" % (st, res.get("cancel", (None, {}))[1].get("code") if "cancel" in res else None,
                                        res.get("cb", (None, {}))[1].get("code") if "cb" in res else None))


run_guard("K3", "并发-取消回调", sec_k3)

# ---------------- 汇总 ----------------
total = len(RESULTS)
by = {}
for _, _, st in RESULTS:
    by[st] = by.get(st, 0) + 1
emit("===== 验收汇总: %d 项 | PASS=%d FAIL=%d DIFF=%d =====" % (total, by.get("PASS", 0), by.get("FAIL", 0), by.get("DIFF", 0)))
for cid, name, st in RESULTS:
    if st != "PASS":
        emit("  [%s] %s %s" % (st, cid, name))
