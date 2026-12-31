import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { test } from "node:test";
import {
  identify,
  digest,
  listCases,
  validateInventory,
} from "./check-test-inventory.mjs";

const root = new URL("..", import.meta.url);
const read = (file) => {
  try {
    return readFileSync(new URL(file, root), "utf8");
  } catch (error) {
    if (error.code === "ENOENT") return undefined;
    throw error;
  }
};
const matrix = JSON.parse(
  read(".BearWhite/sdlc-workflow/tests/测试迁移矩阵.json"),
);
const listed = matrix.cases.map(
  ({
    id,
    title,
    titlePath,
    project,
    file,
    line,
    parameters,
    expectedStatus,
  }) => ({
    id,
    title,
    titlePath,
    project,
    file,
    line,
    parameters,
    expectedStatus,
  }),
);

function errorsAfter(change) {
  const candidate = structuredClone(matrix);
  change(candidate);
  return validateInventory(candidate, listed, read).join("\n");
}

test("Playwright 报告保留嵌套标题、参数和按项目区分的身份", () => {
  const spec = {
    file: "notify.spec.ts",
    line: 17,
    title: "WORKER 通知 390 dark",
    tests: [
      { projectName: "desktop", expectedStatus: "passed" },
      { projectName: "mobile", expectedStatus: "skipped" },
    ],
  };
  const rows = listCases({
    suites: [
      {
        title: spec.file,
        file: spec.file,
        suites: [{ title: "通知", file: spec.file, specs: [spec] }],
      },
    ],
  });
  assert.deepEqual(rows[0].titlePath, ["通知", spec.title]);
  assert.deepEqual(rows[0].parameters, {
    width: 390,
    role: "WORKER",
    theme: "dark",
  });
  assert.equal(
    rows[0].id,
    identify("repair-web/e2e/notify.spec.ts", "desktop", ["通知", spec.title]),
  );
  assert.notEqual(rows[1].id, rows[0].id);
  assert.equal(rows[1].expectedStatus, "skipped");
});

test("完整原始基线及引用通过", () => {
  assert.deepEqual(validateInventory(matrix, listed, read), []);
});

test("相同总数的重复登记与漏项均失败", () => {
  const errors = errorsAfter((candidate) => {
    candidate.cases[0] = candidate.cases[1];
  });
  assert.match(errors, /重复实例/);
  assert.match(errors, /未登记的原用例/);
});

test("无手动完整去向、无效目标与证据引用均失败", () => {
  assert.match(
    errorsAfter((candidate) => {
      candidate.cases[0].targets = [];
    }),
    /缺少原 Playwright/,
  );
  assert.match(
    errorsAfter((candidate) => {
      candidate.cases[0].targets.push("missing");
    }),
    /无效测试去向/,
  );
  assert.match(
    errorsAfter((candidate) => {
      candidate.cases[0].evidence.push("missing");
    }),
    /无效证据引用/,
  );
});

test("既有测试文件中找不到所指用例时失败", () => {
  assert.match(
    errorsAfter((candidate) => {
      const target = Object.values(candidate.testTargets)[0];
      target.selector = "已删除的用例";
    }),
    /无效的目标用例引用/,
  );
});

test("交换真实与模拟标记仍会失败", () => {
  const errors = errorsAfter((candidate) => {
    const real = candidate.cases.find(({ fixture }) => fixture === "real");
    const mixed = candidate.cases.find(
      ({ fixture }) => fixture === "mock-or-mixed",
    );
    real.fixture = "mock-or-mixed";
    mixed.fixture = "real";
  });
  assert.match(errors, /原始环境分类漂移/);
});

test("参数、TC、原断言与原测试文件漂移均被识别", () => {
  assert.match(
    errorsAfter((candidate) => {
      candidate.cases[0].parameters.width = 320;
    }),
    /漂移 parameters/,
  );
  assert.match(
    errorsAfter((candidate) => {
      candidate.cases[0].tc = ["TC-nonexistent-U-01"];
    }),
    /无效的需求 TC/,
  );
  assert.match(
    errorsAfter((candidate) => {
      candidate.cases[0].assertionLines = [999999];
    }),
    /缺少原断言/,
  );
  const driftedRead = (file) =>
    file === listed[0].file ? read(file) + "\n// change" : read(file);
  assert.match(
    validateInventory(matrix, listed, driftedRead).join("\n"),
    /旧用例源文件漂移/,
  );
});

test("新旧清单移除、增加、跳过和同名重复均失败", () => {
  const removed = listed.slice(1);
  assert.match(
    validateInventory(matrix, removed, read).join("\n"),
    /实例不在 Playwright 清单/,
  );
  const added = { ...listed[0], title: "新用例", titlePath: ["新用例"] };
  added.id = identify(added.file, added.project, added.titlePath);
  assert.match(
    validateInventory(matrix, [...listed, added], read).join("\n"),
    /未登记的原用例/,
  );
  const skipped = [{ ...listed[0], expectedStatus: "skipped" }, ...removed];
  assert.match(
    validateInventory(matrix, skipped, read).join("\n"),
    /处于计划跳过/,
  );
  assert.match(
    validateInventory(matrix, [...listed, listed[0]], read).join("\n"),
    /收集到重复实例/,
  );
});

test('historical baseline is immutable, a classified incremental feature is accepted',()=>{
  const candidate=structuredClone(matrix)
  const file='repair-web/e2e/new-feature.spec.ts'
  const source="test('new verified scenario', async ({page})=>{\n  expect(await page.title()).toBe('ok')\n})\n"
  const added={file,title:'new verified scenario',titlePath:['new verified scenario'],project:'desktop',line:1,parameters:{},expectedStatus:'passed'}
  added.id=identify(file,added.project,added.titlePath)
  candidate.sourceDigests[file]=digest(source)
  const readWithNew=p=>p===file?source:read(p)
  candidate.cases.push({...added,origin:'incremental',feature:'auth',fixture:'mock-or-mixed',
    assertionLines:[2],risk:'new explicit regression',tc:matrix.cases[0].tc,targets:['ui-manual'],progress:'retained',evidence:['test-plan']})
  assert.deepEqual(validateInventory(candidate,[...listed,added],readWithNew),[])
  delete candidate.cases.at(-1).feature
  assert.match(validateInventory(candidate,[...listed,added],readWithNew).join('\n'),/explicit incremental/)
  const deleted=structuredClone(matrix);deleted.cases.shift()
  assert.match(validateInventory(deleted,listed.slice(1),read).join('\n'),/Missing historical baseline/)
})

test("V21 更名只能凭原始 Git 行、旧断言及真实一对一风险替换记录保留历史身份", () => {
  assert.equal(matrix.replacements.length, 3);
  for (const link of matrix.replacements) {
    assert.match(errorsAfter(c => { c.replacements = c.replacements.filter(x => x.historicalId !== link.historicalId) }),
      /Missing historical baseline instance/);
    assert.match(errorsAfter(c => { c.replacements.find(x => x.historicalId === link.historicalId).original.risk = "rewritten" }),
      /Invalid historical test replacement/);
    assert.match(errorsAfter(c => { c.cases.find(x => x.id === link.replacementId).historicalAssertions.anchorsSha256 = "0".repeat(64) }),
      /Historical assertion or risk evidence changed/);
  }
  assert.match(errorsAfter(c => { c.replacements.push(c.replacements[0]) }), /Invalid historical test replacement/);
  assert.match(errorsAfter(c => { delete c.sourceRevisions["repair-web/e2e/notification.spec.ts"] }),
    /lacks revision evidence/);
});
