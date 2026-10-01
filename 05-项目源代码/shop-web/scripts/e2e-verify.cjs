/**
 * 前端端到端冒烟验证（需后端 :8080 与 dev server :5173 已启动）。
 * 覆盖：登录 -> 浏览商品 -> 加购 -> 结算下单 -> 模拟支付 -> 商家接单/发货 -> 确认收货 -> 申请售后 -> 商家审核 -> 管理员看板。
 * 用法：node scripts/e2e-verify.cjs [--headed]
 */
const path = require('node:path')
const os = require('node:os')
const fs = require('node:fs')
const { chromium } = require('playwright')

const BASE = process.env.SHOP_WEB_URL || 'http://localhost:5173'
const SHOT_DIR = path.join(os.tmpdir(), 'shop-web-verify')

const consoleErrors = []
let step = 'init'

function ok(name) {
  console.log(`PASS  ${name}`)
}

async function shot(page, name) {
  await page.screenshot({ path: path.join(SHOT_DIR, `${name}.png`), fullPage: false })
}

/** 等待某个业务接口返回 code=0，避免误匹配残留的 ElMessage 提示 */
async function waitBizOk(page, method, urlPredicate, action, label) {
  const respPromise = page.waitForResponse(
    (r) => r.request().method() === method && urlPredicate(r.url()),
    { timeout: 15000 },
  )
  await action()
  const resp = await respPromise
  const json = await resp.json()
  if (json.code !== 0) {
    throw new Error(`${label} 业务失败: code=${json.code} message=${json.message}`)
  }
}

async function login(page, username, password) {
  await page.goto(`${BASE}/login`, { waitUntil: 'networkidle' })
  await page.fill('input[placeholder="请输入用户名"]', username)
  await page.fill('input[placeholder="请输入密码"]', password)
  await page.click('button:has-text("登 录")')
  await page.waitForURL((u) => !u.pathname.startsWith('/login'), { timeout: 10000 })
}

async function logout(page) {
  await page.evaluate(() => localStorage.removeItem('shop_token'))
}

async function main() {
  fs.mkdirSync(SHOT_DIR, { recursive: true })
  const browser = await chromium.launch({ headless: !process.argv.includes('--headed') })
  const page = await browser.newPage({ viewport: { width: 1440, height: 900 } })
  page.on('console', (msg) => {
    if (msg.type() === 'error') consoleErrors.push(`[${step}] ${msg.text()}`)
  })
  page.on('pageerror', (err) => consoleErrors.push(`[${step}] PAGEERROR ${err.message}`))

  // ---------- 用户链路 ----------
  step = 'login-user'
  await login(page, 'user01', 'User@123')
  await page.waitForSelector('.product-grid', { timeout: 10000 })
  await shot(page, '01-products')
  ok('用户登录并进入商品列表')

  step = 'product-detail'
  await page.click('.product-card')
  await page.waitForSelector('.detail-actions', { timeout: 10000 })
  const specBtn = page.locator('.spec-btn').first()
  if (await specBtn.count()) await specBtn.click()
  await page.waitForTimeout(300)
  await shot(page, '02-product-detail')
  ok('商品详情页渲染，规格可选')

  step = 'add-to-cart'
  await waitBizOk(
    page,
    'POST',
    (u) => u.includes('/api/cart/items'),
    () => page.click('button:has-text("加入购物车")'),
    '加入购物车',
  )
  ok('加入购物车成功提示')

  step = 'cart'
  await page.goto(`${BASE}/cart`, { waitUntil: 'networkidle' })
  await page.waitForSelector('.cart-footer', { timeout: 10000 })
  await page.waitForSelector('button:has-text("去结算"):not([disabled])', { timeout: 15000 })
  await shot(page, '03-cart')
  await page.click('button:has-text("去结算")')
  await page.waitForURL('**/checkout', { timeout: 10000 })

  step = 'checkout'
  await page.waitForSelector('.checkout-footer', { timeout: 10000 })
  await shot(page, '04-checkout')
  await page.click('button:has-text("提交订单")')
  await page.waitForURL('**/pay/**', { timeout: 10000 })

  step = 'pay'
  await page.waitForSelector('.pay-actions', { timeout: 10000 })
  await shot(page, '05-pay-cashier')
  await page.click('button:has-text("模拟支付成功")')
  await page.waitForURL((u) => u.pathname.startsWith('/orders/') && u.pathname.length > '/orders/'.length, {
    timeout: 15000,
  })
  const newOrderNo = new URL(page.url()).pathname.split('/').pop()
  console.log('新订单号:', newOrderNo)
  ok('下单并模拟支付成功，跳转订单详情')

  step = 'order-detail-paid'
  await page.waitForSelector('.order-actions', { timeout: 10000 })
  await shot(page, '06-order-detail')

  // ---------- 商家链路 ----------
  await logout(page)
  step = 'login-merchant'
  await login(page, 'merchant', 'Merchant@123')
  await page.waitForSelector('.el-table__row', { timeout: 10000 })
  await page.fill('input[placeholder="订单号"]', newOrderNo)
  await page.click('button:has-text("查询")')
  await page.waitForTimeout(500)
  await shot(page, '07-merchant-orders')
  ok('商家登录并进入订单管理')

  step = 'merchant-accept'
  await waitBizOk(
    page,
    'PUT',
    (u) => u.includes('/api/orders/') && u.includes('/accept'),
    () => page.click('button:has-text("接单")'),
    '商家接单',
  )
  ok('商家接单成功')

  step = 'merchant-ship'
  await page.click('button:has-text("发货")')
  await page.waitForSelector('.el-dialog', { timeout: 10000 })
  await page.fill('input[placeholder="请输入运单号"]', `SF${Date.now()}`)
  await waitBizOk(
    page,
    'PUT',
    (u) => u.includes('/api/orders/') && u.includes('/ship'),
    () => page.click('.el-dialog button:has-text("确认发货")'),
    '商家发货',
  )
  ok('商家发货成功')

  step = 'merchant-aftersale-list'
  await page.goto(`${BASE}/merchant/after-sales`, { waitUntil: 'networkidle' })
  await page.waitForSelector('.el-table', { timeout: 10000 })
  await shot(page, '08-merchant-aftersales')

  // ---------- 用户确认收货 + 申请售后 ----------
  await logout(page)
  step = 'user-confirm'
  await login(page, 'user01', 'User@123')
  await page.goto(`${BASE}/orders/${newOrderNo}`, { waitUntil: 'networkidle' })
  await page.waitForSelector('.order-actions', { timeout: 10000 })
  const confirmBtn = page.locator('button:has-text("确认收货")')
  if (await confirmBtn.count()) {
    const confirmPromise = page.waitForResponse(
      (r) => r.request().method() === 'PUT' && r.url().includes('/confirm-receipt'),
      { timeout: 15000 },
    )
    await confirmBtn.click()
    await page.click('.el-message-box button:has-text("确定")')
    const confirmResp = await confirmPromise
    const confirmJson = await confirmResp.json()
    if (confirmJson.code !== 0) throw new Error(`确认收货业务失败: ${confirmJson.message}`)
    ok('用户确认收货成功')
  }

  step = 'user-aftersale-apply'
  const applyBtn = page.locator('button:has-text("申请售后")')
  if (await applyBtn.count()) {
    await applyBtn.click()
    await page.waitForSelector('.el-dialog', { timeout: 10000 })
    await page.fill('.el-dialog input[placeholder="请填写申请原因"]', '尺寸不合适，需要退款')
    await page.click('.el-dialog button:has-text("提交申请")')
    await page.waitForURL('**/after-sales', { timeout: 10000 })
    await page.waitForSelector('.el-table__row', { timeout: 10000 })
    await shot(page, '09-user-aftersales')
    ok('用户提交售后申请成功')
  } else {
    console.log('SKIP  当前订单状态不支持申请售后（可能已被退款关闭）')
  }

  // ---------- 商家审核 ----------
  await logout(page)
  step = 'merchant-audit'
  await login(page, 'merchant', 'Merchant@123')
  await page.goto(`${BASE}/merchant/after-sales`, { waitUntil: 'networkidle' })
  const approveBtn = page.locator('button:has-text("通过")').first()
  if (await approveBtn.count()) {
    const auditPromise = page.waitForResponse(
      (r) => r.request().method() === 'PUT' && r.url().includes('/audit'),
      { timeout: 15000 },
    )
    await approveBtn.click()
    await page.waitForSelector('.el-dialog', { timeout: 10000 })
    await page.click('.el-dialog button:has-text("确认通过")')
    const auditResp = await auditPromise
    const auditJson = await auditResp.json()
    if (auditJson.code !== 0) throw new Error(`售后审核业务失败: ${auditJson.message}`)
    await shot(page, '10-merchant-audit')
    ok('商家审核通过售后')
  } else {
    console.log('SKIP  没有待审核售后单')
  }

  // ---------- 管理员看板 ----------
  await logout(page)
  step = 'admin-dashboard'
  await login(page, 'admin', 'Admin@123')
  await page.waitForSelector('.stat-cards', { timeout: 10000 })
  await page.waitForTimeout(1200)
  await shot(page, '11-admin-dashboard')
  ok('管理员统计看板渲染（含图表）')

  step = 'admin-reports'
  await page.goto(`${BASE}/admin/reports`, { waitUntil: 'networkidle' })
  await page.waitForSelector('button:has-text("立即导出")', { timeout: 10000 })
  await shot(page, '12-admin-reports')
  ok('报表导出页渲染')

  await browser.close()

  console.log('\n---------- 结果汇总 ----------')
  if (consoleErrors.length) {
    console.log(`控制台错误 ${consoleErrors.length} 条：`)
    consoleErrors.slice(0, 20).forEach((e) => console.log('  ' + e))
    process.exitCode = 2
  } else {
    console.log('控制台无 JS 错误')
  }
}

main().catch((err) => {
  console.error(`FAIL at [${step}]`, err)
  process.exitCode = 1
})
