import assert from 'node:assert/strict'
import fs from 'node:fs'
import os from 'node:os'
import path from 'node:path'
import test from 'node:test'
import { checkUIRule } from './ui-rule-adapter.mjs'

const src = 'repair-web/src/'
const pagePath = src + 'Page.vue'
const assets = new Map(['Shell', 'Base'].map(id => [id, { id, name: id, path: src + id + '.vue' }]))
const rule = {
  requiredComponent: 'Shell',
  forbiddenComponents: ['Base'],
  protectedStyles: [{ selector: '.internal', properties: ['display'] }, { selector: '.shell', properties: ['width'] }],
  protectedVariables: ['--shell-gap'],
  allowedVariants: ['compact'],
}
const imports = "<script setup>\nimport Approved from './Shell.vue'\nimport Primitive from './Base.vue'\n</script>\n"

function fixture(t, template, options = {}) {
  const root = fs.mkdtempSync(path.join(os.tmpdir(), 'ui-rule-adapter-'))
  t.after(() => fs.rmSync(root, { recursive: true, force: true }))
  const records = {
    [pagePath]: imports + '<template>' + template + '</template>' + (options.styles ?? ''),
    [src + 'Base.vue']: '<template><article><slot /></article></template>',
    [src + 'Shell.vue']: [
      '<script setup lang="ts">',
      "import Base from './Base.vue'",
      "defineProps<{ variant?: 'compact' }>()",
      '</script>',
      '<template><Base class="shell"><span class="internal" /><slot name="content" /></Base></template>',
      '<style scoped>.shell { width: 20rem; } .internal { display: block; }</style>',
    ].join('\n'),
    ...options.files,
  }
  for (const [file, content] of Object.entries(records)) {
    const target = path.join(root, file)
    fs.mkdirSync(path.dirname(target), { recursive: true })
    fs.writeFileSync(target, content)
  }
  return checkUIRule({
    root, assets: options.assets ?? assets, rule: options.rule ?? rule, page: { path: pagePath },
    scope: options.scope ?? { kind: 'file', path: pagePath },
    exceptions: options.exceptions ?? [],
    sourceRoots: ['repair-web/src', 'repair-web/public'],
  })
}

test('按真实渲染检查范围、别名、插槽、内部封装和窄例外', t => {
  const result = fixture(t, [
    '<Primitive />',
    '<section data-ui-region="details">',
    '<approved variant="compact">',
    '<template #content><Primitive id="allowed" /><Primitive /></template>',
    '</approved>',
    '</section>',
  ].join('\n'), {
    scope: { kind: 'region', path: pagePath, anchor: "[data-ui-region='details']" },
    exceptions: [{ anchor: '#allowed', component: 'Base', reason: '该位置为独立内容' }],
  })
  assert.deepEqual(result.issues.map(entry => [entry.code, entry.path, entry.line]), [
    ['component-forbidden', pagePath, 8],
  ])
})

test('同名组件不能替代正式来源，未渲染的依赖不成立', t => {
  const result = fixture(t, '<Shell /><Primitive v-if="false" />', {
    scope: { kind: 'file', path: src + 'Shell.vue' },
  })
  assert.deepEqual(result.issues.map(entry => entry.code), ['scope-unreachable'])
})

test('检查局部变量、深层和全局复合选择器以及调用方根行内声明', t => {
  const result = fixture(t, [
    '<section class="wrapper" style="--shell-gap: 0">',
    '<Approved class="alternate" :style="{ width: widthFromState }">',
    '<template #content><div class="slot inner internal"></div></template>',
    '</Approved>',
    '</section>',
  ].join('\n'), {
    styles: [
      '<style scoped>',
      '.wrapper :deep(.shell > .internal) { display: none; }',
      ':global(article.shell.alternate) { width: 3rem; }',
      '.slot.inner { display: none; }',
      '.internal { display: inline; }',
      '.shell { margin: 1rem; }',
      '</style>',
    ].join('\n'),
  })
  assert.deepEqual(result.issues.map(entry => entry.code).sort(), [
    'protected-style', 'protected-style', 'protected-style', 'protected-variable',
  ])
  assert.ok(result.issues.every(entry => entry.path === pagePath && entry.line > 0))
})

test('普通局部样式、业务插槽样式和属主声明通过，未知绑定有报告', t => {
  const result = fixture(t, '<Approved :class="dynamicClass" variant="compact"><template #content><div class="internal" /></template></Approved>', {
    styles: '<style scoped>.internal { display: none; } .shell { margin: 1rem; }</style>',
  })
  assert.deepEqual(result.issues, [])
  assert.ok(result.warnings.some(entry => entry.code === 'dynamic-ui'))
})

test('已渲染的源码依赖支持独立区域，区域外不强制采用', t => {
  const result = fixture(t, '<Wrapper/>', {
    files: {
      [pagePath]: "<script setup>import Wrapper from './Wrapper.vue'</script><template><Wrapper /></template>",
      [src + 'Wrapper.vue']: imports + '<template><main><Primitive /><section id="chosen"><Approved /></section></main></template>',
    },
    scope: { kind: 'region', path: src + 'Wrapper.vue', anchor: '#chosen' },
  })
  assert.deepEqual(result.issues, [])
})

test('例外必须指向约束内真实禁止组件，未渲染的正式 import 不能通过', t => {
  const result = fixture(t, '<section id="target"><div id="exempt"><Primitive /></div></section>', {
    scope: { kind: 'region', path: pagePath, anchor: '#target' },
    exceptions: [{ anchor: '#exempt', component: 'Base', reason: '不能以父容器豁免' }],
  })
  assert.deepEqual(result.issues.map(entry => entry.code), [
    'component-required', 'exception-target', 'component-forbidden',
  ])
})

test('变体名单依据实际 prop 并拒绝未授权的静态值', t => {
  const result = fixture(t, '<Approved variant="wide" />')
  assert.deepEqual(result.issues.map(entry => entry.code), ['variant-forbidden'])
})

test('互斥条件根接收调用方 scoped 标记和属性，真实多根保留边界', t => {
  const conditionalBase = "<script setup>defineProps(['compact'])</script>" +
    '<template><article v-if="compact"><slot/></article><section v-else><slot/></section></template>'
  const styles = '<style scoped>.directory :deep(.internal) { display: none; } :deep(.internal) { display: flex; }</style>'
  const conditional = fixture(t, '<Approved class="directory" style="width: 10rem"/>', {
    files: { [src + 'Base.vue']: conditionalBase },
    styles,
  })
  assert.deepEqual(conditional.issues.map(entry => entry.code), [
    'protected-style', 'protected-style', 'protected-style',
  ])
  const fragment = fixture(t, '<Approved class="directory" style="width: 10rem"/>', {
    rule: { ...rule, protectedStyles: [{ selector: '.internal', properties: ['display'] }] },
    files: { [src + 'Base.vue']: '<template><article><slot/></article><aside /></template>' },
    styles,
  })
  assert.deepEqual(fragment.issues, [])
})

test('第三方组件只能在批准的封装中使用，插槽按调用方核验', t => {
  const id = 'element-plus/ElDrawer'
  const files = {
    [src + 'main.ts']: "import {createApp} from 'vue'; import App from './App.vue'; import Kit from 'element-plus'; createApp(App).use(Kit).mount('#app')",
    [src + 'Shell.vue']: '<template><el-drawer><slot/></el-drawer></template>',
    [pagePath]: imports.replace('</script>', "import {ElDrawer as Alias} from 'element-plus'\n</script>") +
      '<template><Approved>\n<Alias/>\n<el-drawer/>\n<Alias v-if="false"/>\n</Approved></template>',
  }
  const result = fixture(t, '', {
    files, assets: new Map([...assets, [id, {id, name:'ElDrawer', library:'element-plus'}]]),
    rule: { ...rule, forbiddenComponents:[id], allowedVariants:[], protectedVariables:[], protectedStyles:[] },
  })
  assert.deepEqual(result.issues.map(i => [i.code,i.line]), [['component-forbidden',7],['component-forbidden',8]])
  const unresolved = fixture(t, '<Approved/><el-drawer/>', {
    assets: new Map([...assets, [id, {id, name:'ElDrawer', library:'element-plus'}]]),
    rule: { ...rule, forbiddenComponents:[id] },
  })
  assert.ok(unresolved.issues.some(i => i.code === 'component-registration-unresolved'))
})

test('静态对象 class 与普通 class 受相同约束，关闭的类不参与匹配', t => {
  const result = fixture(t, '<Approved :class="{wide:true, hidden:false}"/>', {
    styles: '<style scoped>.wide { width: 8rem } .hidden { width: 0 }</style>',
  })
  assert.deepEqual(result.issues.map(i => i.code), ['protected-style'])
  assert.match(result.issues[0].message, /wide/)
})

test('动态组件的字符串名称不能冒充 setup 导入的组件引用', t => {
  assert.deepEqual(fixture(t, '<component :is="Approved" />').issues, [])
  const literal = fixture(t, '<component is="Approved" />')
  assert.ok(literal.issues.some(issue => issue.code === 'component-required'))
})
