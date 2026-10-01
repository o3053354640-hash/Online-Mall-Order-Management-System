# -*- coding: utf-8 -*-
"""在线商城订单管理系统 - 后端冒烟测试 v2（断言业务 code，HTTP 200 + code 语义）"""
import hashlib, hmac, json, time, urllib.request, urllib.error, sys, uuid

BASE = "http://127.0.0.1:8080"
SECRET = "shop-dev-pay-callback-secret"
passed, failed = [], []

def check(name, cond, extra=""):
    (passed if cond else failed).append(name)
    print(("PASS " if cond else "FAIL ") + name + (" | " + str(extra) if extra else ""))

def req(method, path, body=None, token=None, raw=False):
    data = json.dumps(body).encode("utf-8") if body is not None else None
    r = urllib.request.Request(BASE + path, data=data, method=method)
    r.add_header("Content-Type", "application/json")
    if token: r.add_header("Authorization", "Bearer " + token)
    try:
        with urllib.request.urlopen(r, timeout=30) as resp:
            payload = resp.read()
            return resp.status, (payload if raw else json.loads(payload.decode("utf-8")))
    except urllib.error.HTTPError as e:
        payload = e.read()
        try: return e.code, json.loads(payload.decode("utf-8"))
        except Exception: return e.code, payload

def ec(r, st):
    """effective code: HTTP 非200用HTTP码，否则取body.code（无body结构时按HTTP码）"""
    if isinstance(r, dict) and "code" in r: return r["code"]
    return st

def sign(params):
    s = "&".join(k + "=" + str(v) for k, v in sorted(params.items()) if v is not None and k != "sign")
    return hmac.new(SECRET.encode(), s.encode(), hashlib.sha256).hexdigest()

def callback(pay_no, order_no, success):
    p = {"orderNo": order_no, "payNo": pay_no, "result": "SUCCESS" if success else "FAIL",
         "timestamp": str(int(time.time() * 1000)),
         "tradeNo": "MOCK" + uuid.uuid4().hex[:20] if success else "",
         "failReason": "" if success else "余额不足"}
    p["sign"] = sign(p)
    return req("POST", "/api/pay/callback", p)

def login(u, p):
    st, r = req("POST", "/api/auth/login", {"username": u, "password": p})
    return (r.get("data") or {}).get("token")

tokens = {u: login(u, p) for u, p in
          [("user01", "User@123"), ("user02", "User@123"), ("merchant", "Merchant@123"), ("admin", "Admin@123")]}
for u, t in tokens.items(): check("login " + u, bool(t))
u1, u2, mg, ad = tokens["user01"], tokens["user02"], tokens["merchant"], tokens["admin"]

st, r = req("POST", "/api/auth/login", {"username": "user01", "password": "wrong"})
check("错误密码拒绝(code 400/401)", ec(r, st) in (400, 401), r)
st, r = req("GET", "/api/orders")
check("无 token 拦截(code 401)", ec(r, st) == 401, r)

# ---- 商品 ----
st, r = req("GET", "/api/products?page=1&size=3")
check("商品分页(公开)", ec(r, st) == 0 and len((r.get("data") or {}).get("records", [])) > 0, r.get("code"))
prod = r["data"]["records"][0]
st, r = req("GET", "/api/products/%s" % prod["id"])
skus = r.get("data", {}).get("skus", []) if ec(r, st) == 0 else []
check("商品详情多规格", ec(r, st) == 0 and len(skus) >= 1, "skus=%d" % len(skus))
sku_id = skus[0]["id"]
st, r = req("GET", "/api/categories", token=u1)
check("分类列表", ec(r, st) == 0 and len(r.get("data") or []) > 0, "n=%d" % len(r.get("data") or []))

# ---- 地址 / 购物车 ----
st, r = req("POST", "/api/addresses", {"receiver": "张三", "phone": "13800000001", "province": "广东省",
                                      "city": "深圳市", "district": "南山区", "detail": "科技园 1 号楼 801", "isDefault": 1}, token=u1)
addr_id = (r.get("data") or {}).get("id")
check("新建收货地址", ec(r, st) == 0 and addr_id, r)
st, r = req("POST", "/api/cart/items", {"skuId": sku_id, "quantity": 2}, token=u1)
check("加入购物车", ec(r, st) == 0, r)
st, r = req("PUT", "/api/cart/items", None, token=u1)  # 探测：应为 405/404，不算失败项，仅记录
st, r = req("GET", "/api/cart/items", token=u1)
cart_items = r.get("data") or []
check("购物车含商品", ec(r, st) == 0 and len(cart_items) > 0, "n=%d" % len(cart_items))
cart_id = cart_items[0]["id"] if cart_items else None
st, r = req("PUT", "/api/cart/items/%s" % cart_id, {"quantity": 3}, token=u1)
check("修改购物车数量", ec(r, st) == 0, r)

# ---- 订单主流程 ----
rid = "smoke-" + uuid.uuid4().hex[:8]
st, r = req("POST", "/api/orders", {"addressId": addr_id, "remark": "冒烟单A", "requestId": rid}, token=u1)
order_no = (r.get("data") or {}).get("orderNo")
check("创建订单", ec(r, st) == 0 and order_no, r)
st, r = req("POST", "/api/orders", {"addressId": addr_id, "remark": "重复", "requestId": rid}, token=u1)
check("幂等重试返回原单", ec(r, st) == 0 and (r.get("data") or {}).get("orderNo") == order_no, r)

st, r = req("POST", "/api/pay/orders/%s" % order_no, {"channel": "MOCK_WECHAT"}, token=u1)
pay_no = (r.get("data") or {}).get("payNo")
check("创建支付单", ec(r, st) == 0 and pay_no, r)
st, r = req("GET", "/api/orders/%s" % order_no, token=u1)
check("支付前=待支付", ec(r, st) == 0 and r["data"]["status"] == "PENDING_PAYMENT", r["data"]["status"])

st, r = callback(pay_no, order_no, True)
check("支付回调(验签)成功", ec(r, st) == 0, r)
st, r = req("GET", "/api/orders/%s" % order_no, token=u1)
check("回调后=已支付", ec(r, st) == 0 and r["data"]["status"] == "PAID", r["data"]["status"])
st, r = callback(pay_no, order_no, True)
check("重复回调幂等", ec(r, st) == 0, r)
st, r = req("GET", "/api/orders/%s" % order_no, token=u2)
check("越权查看他人订单 403", ec(r, st) == 403, r)
st, r = req("PUT", "/api/orders/%s/ship" % order_no, {"companyCode": "SF", "trackingNo": "SF123456789"}, token=u1)
check("用户调发货 403", ec(r, st) == 403, r)

# 商家接单 → 发货
st, r = req("PUT", "/api/orders/%s/accept" % order_no, token=mg)
check("商家接单", ec(r, st) == 0, r)
st, r = req("GET", "/api/logistics/companies", token=mg)
check("物流公司列表", ec(r, st) == 0 and len(r.get("data") or []) > 0, r.get("code"))
st, r = req("PUT", "/api/orders/%s/ship" % order_no, {"companyCode": "SF", "trackingNo": "SF123456789"}, token=mg)
check("商家发货", ec(r, st) == 0, r)
st, r = req("GET", "/api/orders/%s/logistics" % order_no, token=u1)
logi = r.get("data") or {}
check("物流信息(运单+轨迹)", ec(r, st) == 0 and (logi.get("shipment") or {}).get("trackingNo") == "SF123456789"
      and len(logi.get("traces") or []) > 0, json.dumps(logi, ensure_ascii=False)[:120])

# 支付失败回调用例（订单C）
req("POST", "/api/cart/items", {"skuId": sku_id, "quantity": 1}, token=u1)
rid_c = "smoke-" + uuid.uuid4().hex[:8]
st, r = req("POST", "/api/orders", {"addressId": addr_id, "requestId": rid_c}, token=u1)
order_c = (r.get("data") or {}).get("orderNo")
st, r = req("POST", "/api/pay/orders/%s" % order_c, {"channel": "MOCK_WECHAT"}, token=u1)
pay_c = (r.get("data") or {}).get("payNo")
st, r = callback(pay_c, order_c, False)
check("失败回调处理", ec(r, st) == 0, r)
st, r = req("GET", "/api/pay/%s" % pay_c, token=u1)
check("支付单标记 FAILED", ec(r, st) == 0 and (r.get("data") or {}).get("status") == "FAILED", (r.get("data") or {}).get("status"))
st, r = req("PUT", "/api/orders/%s/cancel" % order_c, {"reason": "不想买了"}, token=u1)
check("取消未支付订单", ec(r, st) == 0, r)
st, r = req("GET", "/api/orders/%s" % order_c, token=u1)
check("取消后=已取消", ec(r, st) == 0 and (r.get("data") or {}).get("status") == "CANCELLED", (r.get("data") or {}).get("status"))

# ---- 售后流程（订单B：退货退款） ----
req("POST", "/api/cart/items", {"skuId": sku_id, "quantity": 1}, token=u1)
rid_b = "smoke-" + uuid.uuid4().hex[:8]
st, r = req("POST", "/api/orders", {"addressId": addr_id, "requestId": rid_b}, token=u1)
order_b = (r.get("data") or {}).get("orderNo")
st, r = req("POST", "/api/pay/orders/%s" % order_b, {"channel": "MOCK_ALIPAY"}, token=u1)
pay_b = (r.get("data") or {}).get("payNo")
st_cb, r_cb = callback(pay_b, order_b, True)
check("订单B支付回调", ec(r_cb, st_cb) == 0, r_cb)
st_sp, r_sp = req("PUT", "/api/orders/%s/ship" % order_b, {"companyCode": "YT", "trackingNo": "YT987654321"}, token=mg)
check("订单B发货", ec(r_sp, st_sp) == 0, r_sp)
st_cr, r_cr = req("PUT", "/api/orders/%s/confirm-receipt" % order_b, token=u1)
check("订单B确认收货", ec(r_cr, st_cr) == 0, r_cr)
st, r = req("GET", "/api/orders/%s" % order_b, token=u1)
check("确认收货后=已收货(RECEIVED)", ec(r, st) == 0 and r["data"]["status"] == "RECEIVED", r["data"]["status"])

st, r = req("POST", "/api/orders/%s/after-sales" % order_b,
            {"type": "RETURN_REFUND", "reason": "商品有质量问题", "description": "开箱破损",
             "voucherImages": "[\"https://example.com/v1.jpg\"]"}, token=u1)
as_no = (r.get("data") or {}).get("asNo")
check("发起退货退款", ec(r, st) == 0 and as_no, r)
st, r = req("GET", "/api/orders/%s" % order_b, token=u1)
check("订单转入售后中", ec(r, st) == 0 and r["data"]["status"] == "AFTER_SALE", r["data"]["status"])
st, r = req("PUT", "/api/after-sales/%s/audit" % as_no, {"approve": True, "remark": "同意退货"}, token=mg)
check("商家审核通过", ec(r, st) == 0, r)
st, r = req("PUT", "/api/after-sales/%s/return-ship" % as_no, {"trackingNo": "RT555666777"}, token=u1)
check("买家寄回退货", ec(r, st) == 0, r)
st, r = req("PUT", "/api/after-sales/%s/return-confirm" % as_no, token=mg)
check("商家确认收货退款", ec(r, st) == 0, r)
st, r = req("GET", "/api/after-sales/%s" % as_no, token=u1)
asd = r.get("data") or {}
check("售后单完成(FINISHED)", ec(r, st) == 0 and asd.get("status") == "FINISHED", asd.get("status"))

# ---- 统计 / 导出 ----
st, r = req("GET", "/api/stats/overview", token=ad)
check("统计总览", ec(r, st) == 0 and "salesAmount" in json.dumps(r.get("data") or {}, ensure_ascii=False), r.get("code"))
st, r = req("GET", "/api/stats/sales?page=1&size=5", token=ad)
check("销售统计(day维度)", ec(r, st) == 0 and len((r.get("data") or {}).get("rows") or []) > 0, "rows=%d" % len((r.get("data") or {}).get("rows") or []))
st, payload = req("GET", "/api/reports/export?type=sales&format=csv", token=ad, raw=True)
check("导出报表", st == 200 and isinstance(payload, bytes) and len(payload) > 100, "bytes=%d" % (len(payload) if isinstance(payload, bytes) else -1))
check("CSV 带 BOM", isinstance(payload, bytes) and payload[:3] == b"\xef\xbb\xbf", (payload[:6] if isinstance(payload, bytes) else payload))
st, r = req("GET", "/api/stats/overview", token=u1)
check("普通用户访问统计 403", ec(r, st) == 403, r)
st, r = req("POST", "/api/stats/summary/refresh", token=ad)
check("手动刷新日汇总", ec(r, st) == 0, r)

print("\n===== 汇总: %d 通过 / %d 失败 =====" % (len(passed), len(failed)))
if failed:
    print("失败项:", failed); sys.exit(1)



