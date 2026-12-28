# Instructions

- Following Playwright test failed.
- Explain why, be concise, respect Playwright best practices.
- Provide a snippet of code with the fix, if possible.

# Test info

- Name: dispatch.spec.ts >> 管理员统一通知模态框 1440
- Location: e2e\dispatch.spec.ts:957:3

# Error details

```
Error: expect(locator).toHaveCSS(expected) failed

Locator: getByRole('dialog', { name: '通知' }).getByRole('list', { name: '通知列表' }).locator('[data-import-id="9"]').getByRole('link', { name: '查看导入记录' })
Expected: "none"
Timeout: 5000ms
Error: element(s) not found

Call log:
  - Expect "toHaveCSS" getByRole('dialog', { name: '通知' }).getByRole('list', { name: '通知列表' }).locator('[data-import-id="9"]').getByRole('link', { name: '查看导入记录' }) with timeout 5000ms
  - waiting for getByRole('dialog', { name: '通知' }).getByRole('list', { name: '通知列表' }).locator('[data-import-id="9"]').getByRole('link', { name: '查看导入记录' })

```

```yaml
- complementary:
  - text: 校园报修 管理控制台
  - navigation "管理导航":
    - button "工作空间" [expanded]
    - list "尚未开放的工作空间模块":
      - listitem "工作台（暂未开放）": 工作台
      - listitem "工单管理（暂未开放）": 工单管理
    - link "调度安排":
      - /url: /admin/dispatch
    - text: 系统管理
    - link "险情处理":
      - /url: /admin/emergencies
    - link "用户管理":
      - /url: /admin/users
    - link "故障分类":
      - /url: /admin/categories
  - button "个人资料": 系统管理员 管理员
  - button "退出登录"
- banner:
  - button "折叠侧栏" [expanded]
  - text: 系统管理 调度安排
  - button "切换到亮色"
  - button "通知，9 条未读"
  - button "帮助"
- main:
  - heading "调度安排" [level=1]: 调度安排 0
  - link "值班安排":
    - /url: /admin/dispatch/duty
  - link "维修工配置":
    - /url: /admin/dispatch/workers
  - tablist "调度视图":
    - tab "待派单 ，共 0 单" [selected]
    - tab "派单记录"
  - button "故障分类：全部分类": 全部分类
  - button "派单结果：全部结果": 全部结果
  - button "刷新工单"
  - tabpanel "待派单 ，共 0 单":
    - region "待派单工单":
      - heading "待派单" [level=2]
      - paragraph: 按优先级排序
      - status: 暂无待派单工单
    - region "派单详情":
      - status: 请选择待派工单
```

# Test source

```ts
  1167 |               clientWidth: ticket.clientWidth,
  1168 |             },
  1169 |             dot: box(el('.notice-indicator')),
  1170 |             actions: box(el('.notice-actions')),
  1171 |             source: row.getAttribute('data-row-key'),
  1172 |             mark: row.querySelector('.notice-mark') ? box(el('.notice-mark')) : null,
  1173 |             link: row.querySelector('.notice-link') ? box(el('.notice-link')) : null,
  1174 |           }
  1175 |         }),
  1176 |       }
  1177 |     })
  1178 |     expect(measure.panel.x).toBeGreaterThanOrEqual(11)
  1179 |     expect(measure.panel.right).toBeLessThanOrEqual(measure.viewport.layoutWidth - 11)
  1180 |     expect(measure.panel.bottom).toBeLessThanOrEqual(measure.viewport.h)
  1181 |     expect(measure.panel.width).toBeLessThanOrEqual(measure.viewport.layoutWidth - 22)
  1182 |     expect(measure.importRows).toBe(2)
  1183 |     expect(parseFloat(measure.panel.radius)).toBeGreaterThanOrEqual(16)
  1184 |     expect(measure.list.scrollHeight).toBeGreaterThan(measure.list.clientHeight)
  1185 |     expect(measure.list.scrollWidth).toBeLessThanOrEqual(measure.list.clientWidth + 1)
  1186 |     expect(measure.list.scrollbarWidth).toBe('4px')
  1187 |     expect(measure.list.width - measure.list.clientWidth).toBeLessThanOrEqual(4)
  1188 |     for (const row of measure.rows) {
  1189 |       expect(row.background).toBe('rgb(255, 255, 255)')
  1190 |       expect(row.icon.width).toBeCloseTo(36, 2)
  1191 |       expect(row.icon.height).toBeCloseTo(36, 2)
  1192 |       expect(row.title.font).toBe('14px')
  1193 |       expect(row.time.font).toBe('12px')
  1194 |       expect(row.time.right).toBeLessThanOrEqual(row.right)
  1195 |       expect(row.ticket.scrollWidth).toBeLessThanOrEqual(row.ticket.clientWidth + 1)
  1196 |       if (row.mark) {
  1197 |         expect(row.mark.height).toBeGreaterThanOrEqual(32)
  1198 |         expect(row.mark.right).toBeLessThanOrEqual(row.right)
  1199 |       } else expect(row.source).toMatch(/^import:/)
  1200 |       expect(row.title.right <= row.time.x + 1 || row.title.bottom <= row.time.y + 1).toBe(true)
  1201 |     }
  1202 |     const first = measure.rows[0]
  1203 |     expect(Math.abs(first.mark!.y - first.link!.y)).toBeLessThanOrEqual(1)
  1204 |     if (width === 1440) {
  1205 |       expect(measure.panel.height).toBeGreaterThanOrEqual(400)
  1206 |       expect(measure.panel.height).toBeLessThanOrEqual(measure.viewport.h - 32)
  1207 |       expect(measure.rows[0].height).toBeGreaterThanOrEqual(92)
  1208 |       expect(measure.rows[0].height).toBeLessThanOrEqual(110)
  1209 |     }
  1210 |     const target = process.env.DISPATCH_NOTICE_SHOTS
  1211 |     const capture = async (name: string) => {
  1212 |       if (target)
  1213 |         await page.screenshot({
  1214 |           path: resolve(target, 'notice-' + name + '-' + width + '.png'),
  1215 |           fullPage: true,
  1216 |           animations: 'disabled',
  1217 |         })
  1218 |     }
  1219 |     if (target) await writeFile(resolve(target, 'notice-geometry-' + width + '.json'), JSON.stringify(measure, null, 2))
  1220 |     await testInfo.attach('notice-geometry', {
  1221 |       body: JSON.stringify(measure, null, 2),
  1222 |       contentType: 'application/json',
  1223 |     })
  1224 |     await capture('open')
  1225 |     const verifyLongCaseNumber = async (theme: 'light' | 'dark') => {
  1226 |       if (width !== 320) return
  1227 |       const title = rows.locator('strong').filter({ hasText: /#123456789012345678901234567890$/ })
  1228 |       await title.scrollIntoViewIfNeeded()
  1229 |       await expect(title).toBeVisible()
  1230 |       const geometry = await title.evaluate((element) => {
  1231 |         const titleBox = element.getBoundingClientRect()
  1232 |         const range = document.createRange()
  1233 |         range.selectNodeContents(element)
  1234 |         return {
  1235 |           text: element.textContent,
  1236 |           clientWidth: element.clientWidth,
  1237 |           scrollWidth: element.scrollWidth,
  1238 |           lines: Array.from(range.getClientRects()).map((line) => ({
  1239 |             width: line.width,
  1240 |             withinTitle: line.left >= titleBox.left - 1 && line.right <= titleBox.right + 1,
  1241 |           })),
  1242 |         }
  1243 |       })
  1244 |       expect(geometry.text).toContain('#123456789012345678901234567890')
  1245 |       expect(geometry.scrollWidth).toBeLessThanOrEqual(geometry.clientWidth + 1)
  1246 |       expect(geometry.lines.length).toBeGreaterThan(1)
  1247 |       expect(geometry.lines.every((line) => line.withinTitle)).toBe(true)
  1248 |       await capture('full-case-number-' + theme)
  1249 |       await testInfo.attach('full-case-number-' + theme, {
  1250 |         body: JSON.stringify(geometry, null, 2),
  1251 |         contentType: 'application/json',
  1252 |       })
  1253 |       await list.evaluate((element) => (element.scrollTop = 0))
  1254 |     }
  1255 |     const verifyViewLinkStyles = async (theme: 'light' | 'dark') => {
  1256 |       const viewLinks = [
  1257 |         rows.first().getByRole('link', { name: '查看险情' }),
  1258 |         rows.getByRole('link', { name: '查看工单' }),
  1259 |         importRow.getByRole('link', { name: '查看导入记录' }),
  1260 |       ]
  1261 |       const background = theme === 'light' ? 'rgb(226, 239, 255)' : 'rgb(34, 60, 93)'
  1262 |       for (const [index, link] of viewLinks.entries()) {
  1263 |         await link.focus()
  1264 |         await page.keyboard.press('Tab')
  1265 |         await page.keyboard.press('Shift+Tab')
  1266 |         await expect(link).toBeFocused()
> 1267 |         await expect(link).toHaveCSS('text-decoration-line', 'none')
       |                            ^ Error: expect(locator).toHaveCSS(expected) failed
  1268 |         await expect(link).toHaveCSS('outline-style', 'solid')
  1269 |         await expect(link).toHaveCSS('background-color', background)
  1270 |         if (index === 0) await capture('view-focus-' + theme)
  1271 |         await link.evaluate((element) => (element as HTMLElement).blur())
  1272 |         await link.hover()
  1273 |         await expect(link).not.toBeFocused()
  1274 |         await expect(link).toHaveCSS('text-decoration-line', 'none')
  1275 |         await expect(link).toHaveCSS('background-color', background)
  1276 |         if (index === 0) await capture('view-hover-' + theme)
  1277 |       }
  1278 |     }
  1279 |     await verifyLongCaseNumber('light')
  1280 |     await verifyViewLinkStyles('light')
  1281 |     await page.keyboard.press('Escape')
  1282 |     await expect(panel).toBeHidden()
  1283 |     await page.getByRole('button', { name: '切换到暗色' }).click()
  1284 |     await expect(page.locator('html')).toHaveAttribute('data-theme', 'dark')
  1285 |     await trigger.click()
  1286 |     await expect(panel).toBeVisible()
  1287 |     await verifyLongCaseNumber('dark')
  1288 |     await verifyViewLinkStyles('dark')
  1289 |     await page.keyboard.press('Escape')
  1290 |     await expect(panel).toBeHidden()
  1291 |     await page.getByRole('button', { name: '切换到亮色' }).click()
  1292 |     await expect(page.locator('html')).toHaveAttribute('data-theme', 'light')
  1293 |     await trigger.click()
  1294 |     await expect(panel).toBeVisible()
  1295 |     const markButton = rows.first().getByRole('button', { name: '标记已读' })
  1296 |     await rows.first().getByRole('link', { name: '查看险情' }).focus()
  1297 |     await page.keyboard.press('Tab')
  1298 |     await expect(markButton).toBeFocused()
  1299 |     await expect(markButton).toHaveCSS('text-decoration-line', 'none')
  1300 |     await expect(markButton).toHaveCSS('outline-style', 'solid')
  1301 |     await expect(markButton).toHaveCSS('background-color', 'rgb(226, 239, 255)')
  1302 |     await capture('focus')
  1303 |     await markButton.hover()
  1304 |     await expect(markButton).toHaveCSS('text-decoration-line', 'none')
  1305 |     await markButton.click()
  1306 |     await expect(panel.getByRole('alert')).toContainText('未能标记已读，请重试')
  1307 |     await expect(panel.locator('.unified-notice-count')).toHaveText('9 条未读')
  1308 |     await rows.first().getByRole('button', { name: '标记已读' }).click()
  1309 |     const readRow = rows.filter({ hasText: '险情无人接管 · #87' })
  1310 |     await expect(readRow.getByText('已读', { exact: true })).toHaveCSS('color', 'rgb(21, 128, 61)')
  1311 |     await expect(readRow.getByRole('button', { name: '标记已读' })).toHaveCount(0)
  1312 |     await expect(readRow.getByText('已读', { exact: true })).toBeFocused()
  1313 |     await expect(panel.locator('.unified-notice-count')).toHaveText('8 条未读')
  1314 |     expect(marked).toEqual(['9', '9'])
  1315 |     await expect(rows.first().getByRole('link', { name: '查看险情' })).toHaveAttribute(
  1316 |       'href',
  1317 |       '/admin/emergencies?event=87',
  1318 |     )
  1319 |     await capture('read')
  1320 |     await list.evaluate((el) => {
  1321 |       el.scrollTop = el.scrollHeight
  1322 |     })
  1323 |     await expect.poll(() => list.evaluate((el) => el.scrollTop)).toBeGreaterThan(0)
  1324 |     await capture('scroll')
  1325 |     await page.keyboard.press('Escape')
  1326 |     await expect(panel).toBeHidden()
  1327 |     await expect(trigger).toBeFocused()
  1328 |     await trigger.click()
  1329 |     await expect(panel).toBeVisible()
  1330 |     await panel.getByRole('link', { name: '查看工单' }).click()
  1331 |     await expect(panel).toBeHidden()
  1332 |     await expect(page).toHaveURL(/admin\/dispatch\?ticket=10/)
  1333 |     await page.goto('/admin/categories')
  1334 |     await expect(trigger).toHaveAccessibleName('通知，8 条未读')
  1335 |     await trigger.click()
  1336 |     await expect(panel.locator('.unified-notice-count')).toHaveText('8 条未读')
  1337 |     await expect(readRow.getByText('已读', { exact: true })).toBeVisible()
  1338 |     await readRow.getByRole('link', { name: '查看险情' }).click()
  1339 |     await expect(page).toHaveURL(/admin\/emergencies\?event=87/)
  1340 |     await expect(panel).toBeHidden()
  1341 |     expect(marked).toEqual(['9', '9'])
  1342 |     // 普通通知仍存在但导入为空时，不渲染一个孤立导入空区。
  1343 |     jobs = []
  1344 |     await page.goto('/admin/dispatch')
  1345 |     await trigger.click()
  1346 |     await expect(rows).toHaveCount(9)
  1347 |     await expect(list.locator('[data-import-id]')).toHaveCount(0)
  1348 |     await expect(panel.getByText('暂无导入通知')).toHaveCount(0)
  1349 |     await expect(panel.getByRole('link', { name: '查看导入记录' })).toHaveCount(0)
  1350 |     await expect(panel.locator('.el-dialog__footer')).toHaveCount(0)
  1351 |     await capture('no-import')
  1352 |     await page.keyboard.press('Escape')
  1353 |     // 只有导入任务时未读仍为0，不能假标记已读。
  1354 |     items = []
  1355 |     jobs = [job]
  1356 |     await page.goto('/admin/dispatch')
  1357 |     await trigger.click()
  1358 |     await expect(panel.locator('.unified-notice-count')).toHaveText('0 条未读')
  1359 |     await expect(allRows).toHaveCount(1)
  1360 |     await expect(importRow.getByRole('button', { name: '标记已读' })).toHaveCount(0)
  1361 |     await capture('import-only')
  1362 |     await importRow.getByRole('link', { name: '查看导入记录' }).click()
  1363 |     await expect(page).toHaveURL(/admin\/users\/import#import-history/)
  1364 |     await expect(panel).toBeHidden()
  1365 |     jobs = []
  1366 |     await page.goto('/admin/dispatch')
  1367 |     await page.getByRole('button', { name: '通知', exact: true }).click()
```