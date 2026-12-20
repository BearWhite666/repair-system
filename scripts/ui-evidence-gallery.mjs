import fs from 'node:fs'
import path from 'node:path'
import { createRequire } from 'node:module'
const require = createRequire(path.resolve('repair-web/package.json'))
const { chromium } = require('@playwright/test')
const folders = ['.BearWhite/sdlc-workflow/build/archive/auth/证据', '.BearWhite/sdlc-workflow/build/archive/category/证据', '.BearWhite/sdlc-workflow/build/archive/users/证据']
const browser = await chromium.launch({ channel: 'msedge', headless: true })
try {
  const page = await browser.newPage({ viewport: { width: 1440, height: 1000 } })
  fs.mkdirSync('repair-web/test-results/ui-gallery', { recursive: true })
  for (const folder of folders) {
    const report = JSON.parse(fs.readFileSync(folder + '/浏览器验证.json', 'utf8'))
    const keys = [...new Set(report.shots.map(s => s.route + '|' + s.width))]
    for (const key of keys) {
      const shots = report.shots.filter(s => s.route + '|' + s.width === key)
      const markup = shots.map(s => `<figure><figcaption>${s.state} · ${s.width}</figcaption><img src="data:image/png;base64,${fs.readFileSync(s.path).toString('base64')}"></figure>`).join('')
      await page.setContent(`<style>body{font:16px sans-serif;background:#dbe3eb;margin:16px}section{display:grid;grid-template-columns:repeat(3,1fr);gap:12px}figure{margin:0;background:white;padding:8px}figcaption{font-weight:bold;padding:6px}img{width:100%;display:block}</style><h1>截图索引 · ${key} · 原图缩略展示</h1><section>${markup}</section>`)
      await page.locator('img').evaluateAll(images => Promise.all(images.map(image => image.decode())))
      const filename = key.replaceAll('/', '-').replace('|', '-') + '.png'
      await page.screenshot({ path: 'repair-web/test-results/ui-gallery/' + filename, fullPage: true })
    }
  }
} finally { await browser.close() }
