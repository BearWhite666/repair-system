#!/usr/bin/env node
/**
 * 通用页面截图脚本（sdlc:build 视觉门用）
 *
 * 用法: node ui-screenshot.mjs <url> [output.png] [width] [height]
 * 示例: node ui-screenshot.mjs http://localhost:5173 ./shot.png 1440 900
 *
 * 截图引擎：使用当前项目解析到的 playwright 或 puppeteer。
 * 两者均不可用时输出安装指引并以退出码 1 结束；上层改用其他截图执行器，全部不可用则停止并报警，不得以手动截图替代。
 */
import { createRequire } from 'node:module';

const require = createRequire(process.cwd() + '/');

const args = process.argv.slice(2);
const [url, output = 'screenshot.png', width = '1440', height = '900'] = args;

if (!url) {
  console.error('用法: node screenshot.mjs <url> [output.png] [width] [height]');
  process.exit(1);
}

let engine = null;
let launchFn = null;

try {
  const playwright = require('playwright');
  engine = 'playwright';
  launchFn = () => playwright.chromium.launch();
} catch {
  try {
    const puppeteer = require('puppeteer');
    engine = 'puppeteer';
    launchFn = () => puppeteer.launch();
  } catch {
    /* 两种引擎都不可用 */
  }
}

if (!launchFn) {
  console.error(
    '未检测到 playwright 或 puppeteer。请在项目中安装其一后重试：\n' +
      '  npm i -D playwright && npx playwright install chromium\n' +
      '或改用 IDE 预览 / 无头 Chrome/Edge 执行截图；若宿主不具备任何截图执行器，流程将停止并报警，不得以手动截图替代。'
  );
  process.exit(1);
}

const browser = await launchFn();
try {
  const page = await browser.newPage({
    viewport: { width: Number(width), height: Number(height) },
  });
  await page.goto(url, { waitUntil: 'networkidle', timeout: 30000 });
  await page.screenshot({ path: output, fullPage: false });
  console.log(`[${engine}] 已保存截图: ${output}`);
} catch (err) {
  console.error(`截图失败: ${err.message}`);
  process.exitCode = 1;
} finally {
  await browser.close();
}
