import { createHash } from "node:crypto";
import { existsSync, mkdtempSync, readFileSync, rmSync } from "node:fs";
import { spawnSync } from "node:child_process";
import { tmpdir } from "node:os";
import { join, resolve } from "node:path";
import { fileURLToPath, pathToFileURL } from "node:url";

const root = fileURLToPath(new URL("..", import.meta.url));
const matrixFile = ".BearWhite/sdlc-workflow/tests/测试迁移矩阵.json";
const planFile = ".BearWhite/sdlc-workflow/tests/测试计划.md";
const uiConfig = "playwright.ui.config.ts";
const legacyFile = /^repair-web\/e2e\/[\w-]+\.spec\.ts$/;

const originalBaseline = JSON.parse(readFileSync(new URL('./ui-migration-baseline.json',import.meta.url),'utf8'));
const validFeatures = new Set(['auth','category','users','dispatch','progress','report','notification','task']);
const assertionAnchor =
  /\bexpect(?:\.poll|\.soft)?\s*\(|\b(?:assert|verify|check|ensure|exercise)[\w]*\(page/;
export const digest = (text) =>
  createHash("sha256").update(text.replace(/\r\n/g, "\n")).digest("hex");
const present = (text) => typeof text === "string" && text.trim().length > 0;

export function identify(file, project, titlePath) {
  return (
    "PW-" + digest(JSON.stringify([file, project, titlePath])).slice(0, 20)
  );
}

export function readParameters(titlePath) {
  const title = titlePath.at(-1);
  const dimensions =
    /\b(320|390|768|1024|1100|1366|1440|1672|1920)(?:x(\d+))?(?=\s|$)/.exec(
      title,
    );
  const role = /\b(REPORTER|WORKER|ADMIN|duty)\b/i.exec(title);
  const theme = /\b(light|dark)\b/.exec(title);
  const version = /V\d+/g;
  const hazard = /待确认 (ROUTING|REVIEW|ALERT|普通)/.exec(title);
  const columns = /(\d+) columns/.exec(title);
  const versions = [...title.matchAll(version)].map(([value]) => value);
  return {
    ...(dimensions && { width: Number(dimensions[1]) }),
    ...(dimensions?.[2] && { height: Number(dimensions[2]) }),
    ...(role && { role: role[1].toUpperCase() }),
    ...(theme && { theme: theme[1] }),
    ...(versions.length && { versions }),
    ...(hazard && { hazard: hazard[1] }),
    ...(columns && { columns: Number(columns[1]) }),
    ...(/实拍 (tasks|duty)\b/.test(title) && {
      surface: /实拍 (tasks|duty)\b/.exec(title)[1],
    }),
  };
}

export function listCases(report) {
  if (report.errors?.length || !Array.isArray(report.suites)) {
    throw new Error("Playwright 清单报告无效或包含收集错误");
  }
  const instances = [];
  function visit(suite, titlePath) {
    for (const spec of suite.specs ?? []) {
      const path = [...titlePath, spec.title];
      const file = "repair-web/e2e/" + spec.file.replaceAll("\\", "/");
      for (const test of spec.tests) {
        instances.push({
          id: identify(file, test.projectName, path),
          title: spec.title,
          titlePath: path,
          project: test.projectName,
          file,
          line: spec.line,
          parameters: readParameters(path),
          expectedStatus: test.expectedStatus,
        });
      }
    }
    for (const child of suite.suites ?? [])
      visit(child, [...titlePath, child.title]);
  }
  for (const suite of report.suites) visit(suite, []);
  return instances;
}

export function validateInventory(matrix, listed, readRepoFile) {
  const errors = [];
  const sources = new Map();
  function load(file) {
    if (
      typeof file !== "string" ||
      !/^(?:repair-web|repair-server|\.BearWhite)\//.test(file) ||
      file.split("/").some((part) => part === ".." || part === ".") ||
      file.includes("\\")
    )
      return undefined;
    if (!sources.has(file)) sources.set(file, readRepoFile(file));
    return sources.get(file);
  }
  const rows = Array.isArray(matrix?.cases) ? matrix.cases : [];
  const files = new Set(listed.map(({ file }) => file));
  if (matrix?.schema !== 1 || matrix?.baseline !== "ec18a54")
    errors.push("基线或清单版本无效");
  const baseline = Object.values(originalBaseline);
  if (baseline.length !== 293 || new Set(baseline.map(row=>row.file)).size !== 12 ||
      baseline.filter(row=>row.fixture==='real').length !== 9 ||
      baseline.filter(row=>row.fixture==='mock-or-mixed').length !== 284)
    errors.push("Invalid historical baseline (293 / 12 / 9 / 284)");
  if (rows.length !== listed.length || rows.length < baseline.length)
    errors.push("Inventory must list every original and incremental instance");
  if (Object.keys(matrix?.sourceDigests ?? {}).length !== files.size)
    errors.push("旧用例文件指纹数量不匹配");
  for (const file of files) {
    const source = legacyFile.test(file) && load(file);
    if (!source || matrix?.sourceDigests?.[file] !== digest(source))
      errors.push("旧用例源文件漂移 " + file);
  }

  const sourceIds = new Map(listed.map((entry) => [entry.id, entry]));
  if (sourceIds.size !== listed.length)
    errors.push("Playwright 收集到重复实例");
  const seen = new Set();
  const evidence = matrix?.evidence ?? {};
  const tests = matrix?.testTargets ?? {};
  const plan = new Set(
    (load(planFile) ?? "").match(/\bTC-[a-z][\w-]+-\d+\b/g) ?? [],
  );
  const targetsInUse = new Set();
  const evidenceInUse = new Set();

  for (const row of rows) {
    const { id, file, targets, evidence: evidenceIds } = row;
    const fail = (message) => errors.push(id + " " + message);
    if (seen.has(id)) fail("重复实例");
    seen.add(id);
    const original = sourceIds.get(id);
    if (!original) fail("矩阵实例不在 Playwright 清单");
    else {
      for (const field of [
        "title",
        "titlePath",
        "project",
        "file",
        "line",
        "parameters",
        "expectedStatus",
      ]) {
        if (JSON.stringify(row[field]) !== JSON.stringify(original[field]))
          fail("Playwright 收集信息漂移 " + field);
      }
      if (original.expectedStatus !== "passed")
        fail("原始用例处于计划跳过/失败状态");
      const baselineRow = originalBaseline[id];
      if (baselineRow) {
        if (row.fixture !== baselineRow.fixture || row.file !== baselineRow.file || row.origin === 'incremental')
          fail("\u539f\u59cb\u73af\u5883\u5206\u7c7b\u6f02\u79fb");
      } else if (row.origin !== 'incremental' || !validFeatures.has(row.feature) ||
        !['real','mock-or-mixed'].includes(row.fixture)) {
        fail('New UI instance requires explicit incremental origin, feature and fixture');
      }
    }

    const sourceLines = load(file)?.split(/\r?\n/) ?? [];
    if (
      !Array.isArray(row.assertionLines) ||
      !row.assertionLines.length ||
      row.assertionLines.some(
        (line) =>
          !Number.isInteger(line) ||
          line < row.line ||
          !assertionAnchor.test(sourceLines[line - 1] ?? ""),
      ) ||
      !present(row.risk)
    )
      fail("缺少原断言定位或风险");
    if (
      !Array.isArray(row.tc) ||
      !row.tc.length ||
      row.tc.some((ref) => !plan.has(ref))
    )
      fail("缺少或无效的需求 TC");
    if (
      !Array.isArray(targets) ||
      !targets.includes("ui-manual") ||
      new Set(targets).size !== targets.length
    ) {
      fail("缺少原 Playwright 手动全量去向或存在重复去向");
    } else {
      for (const target of targets) {
        if (target === "ui-manual") continue;
        if (!Object.hasOwn(tests, target)) fail("无效测试去向 " + target);
        else targetsInUse.add(target);
      }
      const isLowered = targets.some(
        (target) => tests[target]?.status === "new-local-pass",
      );
      const expectedProgress = isLowered
        ? "partially-migrated"
        : targets.length > 1
          ? "related-coverage"
          : "retained";
      if (row.progress !== expectedProgress) fail("迁移进度与去向不一致");
    }
    if (
      !Array.isArray(evidenceIds) ||
      (Object.hasOwn(originalBaseline,id) ? !evidenceIds.includes("baseline-list") :
        !evidenceIds.some(ref=>ref!=='baseline-list')) ||
      new Set(evidenceIds).size !== evidenceIds.length
    )
      fail("缺少清单证据或证据重复");
    else {
      for (const ref of evidenceIds) {
        if (!Object.hasOwn(evidence, ref)) fail("无效证据引用 " + ref);
        else evidenceInUse.add(ref);
      }
    }
  }
  for (const id of sourceIds.keys())
    if (!seen.has(id)) errors.push(id + " 未登记的原用例");
  for (const id of Object.keys(originalBaseline))
    if (!seen.has(id) || !sourceIds.has(id)) errors.push(id+" Missing historical baseline instance");


  for (const [id, target] of Object.entries(tests)) {
    const isVitest = /^repair-web\/src\/.*\.test\.ts$/.test(target.file);
    const isJava = /^repair-server\/src\/test\/.*Test\.java$/.test(target.file);
    const source = load(target.file);
    if (
      (!isVitest && !isJava) ||
      !source ||
      !present(target.selector) ||
      !(isVitest
        ? [`'${target.selector}'`, `"${target.selector}"`].some((value) =>
            source.includes(value),
          )
        : source.includes(target.selector + "(")) ||
      !present(target.scope) ||
      !["existing-unverified", "new-local-pass", "new-unverified"].includes(
        target.status,
      )
    ) {
      errors.push(id + " 无效的目标用例引用");
    }
    if (!targetsInUse.has(id)) errors.push(id + " 目标用例没有关联原实例");
  }
  for (const [id, ref] of Object.entries(evidence)) {
    if (
      !load(ref.file) ||
      !present(ref.scope) ||
      (ref.anchor && !load(ref.file).includes(ref.anchor))
    ) {
      errors.push(id + " 无效证据文件或定位");
    }
    if (!evidenceInUse.has(id)) errors.push(id + " 证据未使用");
  }
  return errors;
}

function collect() {
  const directory = mkdtempSync(join(tmpdir(), "repair-test-inventory-"));
  const reportFile = join(directory, "playwright.json");
  const webRoot = join(root, "repair-web");
  try {
    const result = spawnSync(
      process.execPath,
      [
        "node_modules/@playwright/test/cli.js",
        "test",
        "--config",
        uiConfig,
        "--list",
        "--reporter=json",
      ],
      {
        cwd: webRoot,
        env: { ...process.env, PLAYWRIGHT_JSON_OUTPUT_FILE: reportFile },
        encoding: "utf8",
      },
    );
    if (result.error) throw result.error;
    if (result.status !== 0 || !existsSync(reportFile)) {
      throw new Error(
        "Playwright 清单收集失败\n" + result.stderr + result.stdout,
      );
    }
    return listCases(JSON.parse(readFileSync(reportFile, "utf8")));
  } finally {
    rmSync(directory, { recursive: true, force: true });
  }
}

if (
  process.argv[1] &&
  import.meta.url === pathToFileURL(resolve(process.argv[1])).href
) {
  try {
    const matrix = JSON.parse(readFileSync(join(root, matrixFile), "utf8"));
    const listed = collect();
    const errors = validateInventory(matrix, listed, (file) => {
      const path = join(root, file);
      return existsSync(path) ? readFileSync(path, "utf8") : undefined;
    });
    if (errors.length) throw new Error(errors.join("\n"));
    console.log('Playwright inventory PASS: historical 293 + incremental '+(listed.length-293)+'; '+new Set(listed.map(c=>c.file)).size+' files');
  } catch (error) {
    console.error(error.message);
    process.exitCode = 1;
  }
}
