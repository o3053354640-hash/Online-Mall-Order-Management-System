# -*- coding: utf-8 -*-
"""复现 F2（失败回调后重新发起支付）与 D2（幂等并发）的独立脚本，不触发全量验收。"""
import hashlib, hmac, json, sys, threading, time, uuid
import urllib.parse, urllib.request, urllib.error

BASE = "http://127.0.0.1:8080"
SECRET = "shop-dev-pay-callback-secret"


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
            return e.code, {"raw": payload[:200].decode("utf-8", "replace")}


def login(u, p):
    st, r = req("POST", "/api/auth/login", {"username": u, "password": p})
    return (r.get("data") or {}).get("token") if r.get("code") == 0 else None


def sign(params, secret=SECRET):
    s = "&".join(k + "=" + str(v) for k, v in sorted(params.items()) if v is not None and k != "sign")
    return hmac.new(secret.encode(), s.encode(), hashlib.sha256).hexdigest()


def callback(pay_no, order_no, success, secret=SECRET):
    params = {"payNo": pay_no, "orderNo": order_no,
              "result": "SUCCESS" if success else "FAIL",
              "tradeNo": "TR" + uuid.uuid4().hex[:12] if success else None,
              "failReason": None if success else "余额不足", "timestamp": int(time.time() * 1000)}
    params["sign"] = sign(params, secret)
    return req("POST", "/api/pay/callback", params)


def main():
    u1 = login("user01", "User@123")
    mg = login("merchant", "Merchant@123")
    st, r = req("GET", "/api/addresses", token=u1)
    addr = (r.get("data") or [{}])[0].get("id")
    st, r = req("GET", "/api/products?page=1&size=1&name=验收-颜色尺寸", token=u1)
    pid = r["data"]["records"][0]["id"]
    st, r = req("GET", "/api/products/%s" % pid, token=u1)
    skuid = r["data"]["skus"][0]["id"]

    def fresh_order(remark):
        req("POST", "/api/cart/items", {"skuId": skuid, "quantity": 1}, token=u1)
        st, r = req("POST", "/api/orders", {"addressId": addr, "remark": remark}, token=u1)
        if r.get("code") != 0:
            print(remark, "下单失败:", json.dumps(r, ensure_ascii=False)[:200]); sys.exit(1)
        return r["data"]["orderNo"]

    # ---- F2 复现 ----
    no = fresh_order("复现-F2")
    c, pay = req("POST", "/api/pay/orders/%s" % no, {"channel": "MOCK_WECHAT"}, token=u1)
    pay_no = (pay.get("data") or {}).get("payNo")
    print("F2 首次支付单:", pay_no, "code=", c)
    st, r = callback(pay_no, no, False)
    print("F2 失败回调:", st, json.dumps(r, ensure_ascii=False)[:120])
    c2, pay3 = req("POST", "/api/pay/orders/%s" % no, {"channel": "MOCK_WECHAT"}, token=u1)
    print("F2 重新发起支付: code=", c2, json.dumps(pay3, ensure_ascii=False)[:250])
    st, r = req("PUT", "/api/orders/%s/cancel" % no, token=u1)
    print("F2 收尾取消:", st)

    # ---- D2 复现：同幂等令牌并发 5 次，打印每笔响应 ----
    req("POST", "/api/cart/items", {"skuId": skuid, "quantity": 1}, token=u1)
    rid = "ACC-" + uuid.uuid4().hex
    outs = []

    def once():
        outs.append(req("POST", "/api/orders",
                        {"addressId": addr, "remark": "复现-D2", "requestId": rid}, token=u1))
    tl = [threading.Thread(target=once) for _ in range(5)]
    [t.start() for t in tl]
    [t.join() for t in tl]
    for i, (st, r) in enumerate(outs):
        d = r.get("data") or {}
        print("D2 第%d笔: http=%s code=%s orderNo=%s dup=%s" % (
            i + 1, st, r.get("code"), d.get("orderNo"), d.get("duplicated")))
    no2 = (outs[0][1].get("data") or {}).get("orderNo")
    if no2:
        req("PUT", "/api/orders/%s/cancel" % no2, token=u1)


if __name__ == "__main__":
    main()
