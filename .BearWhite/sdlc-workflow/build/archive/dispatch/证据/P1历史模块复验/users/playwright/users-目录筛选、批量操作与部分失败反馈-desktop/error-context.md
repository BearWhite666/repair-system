# Instructions

- Following Playwright test failed.
- Explain why, be concise, respect Playwright best practices.
- Provide a snippet of code with the fix, if possible.

# Test info

- Name: users.spec.ts >> 目录筛选、批量操作与部分失败反馈
- Location: e2e\users.spec.ts:577:1

# Error details

```
Error: expect(locator).toContainText(expected) failed

Locator: getByRole('dialog', { name: '通知' })
Expected substring: "暂无通知"
Received string:    "通知站内与导入通知全部通知0 条未读通知暂时无法读取，请重试 重试"
Timeout: 5000ms

Call log:
  - Expect "toContainText" getByRole('dialog', { name: '通知' }) with timeout 5000ms
  - waiting for getByRole('dialog', { name: '通知' })
    14 × locator resolved to <div role="dialog" aria-label="通知" aria-modal="true" class="el-overlay-dialog" aria-describedby="el-id-7042-4">…</div>
       - unexpected value "通知站内与导入通知全部通知0 条未读通知暂时无法读取，请重试 重试"

```

```yaml
- dialog "通知":
  - banner:
    - heading "通知" [level=2]
    - paragraph: 站内与导入通知
    - button "Close this dialog":
      - img
  - region "通知列表区域":
    - heading "全部通知" [level=3]
    - text: 0 条未读
    - alert:
      - text: 通知暂时无法读取，请重试
      - button "重试"
```

# Test source

```ts
  626 |                   (k) => !params.get(k) || params.get(k) === u[k as keyof typeof u],
  627 |                 ) && u.displayName.includes(params.get('q') || ''),
  628 |             ),
  629 |           ),
  630 |         )
  631 |       }
  632 |       if (path.endsWith('/status')) {
  633 |         const id = path.split('/').at(-2)!
  634 |         patched.push(id)
  635 |         expect(route.request().postDataJSON()).toEqual({ status: 'DISABLED', version: 0 })
  636 |         if (id === '2') return route.fulfill({ status: 409, json: { code: 40901, message: '资料已更新' } })
  637 |         people[Number(id) - 1].status = 'DISABLED'
  638 |         return reply(null)
  639 |       }
  640 |       return route.abort()
  641 |     },
  642 |   )
  643 |   await page.goto('/admin/users')
  644 |   const save = (name: string) =>
  645 |     page.screenshot({ path: testInfo.outputPath(name + '.png'), fullPage: true, animations: 'disabled' })
  646 |   async function verifyGradient(dark: boolean) {
  647 |     const reference = await page.context().newPage()
  648 |     try {
  649 |       await reference.setViewportSize(page.viewportSize()!)
  650 |       await reference.goto(pathToFileURL(resolve('../.BearWhite/sdlc-workflow/ui/baseline/account.html')).href)
  651 |       // 在历史基准上应用 §9.1 新增的统一间距与滚动条占位。
  652 |       await reference.addStyleTag({
  653 |         content: 'html { scrollbar-gutter: stable } article { margin-top: 26px !important }',
  654 |       })
  655 |       await reference.evaluate((on) => document.body.classList.toggle('night', on), dark)
  656 |       const probe = async (target: typeof page) => {
  657 |         const png = await target.screenshot({ animations: 'disabled' })
  658 |         return target.evaluate(async (base64) => {
  659 |           const image = new Image()
  660 |           image.src = 'data:image/png;base64,' + base64
  661 |           await image.decode()
  662 |           const canvas = document.createElement('canvas')
  663 |           canvas.width = image.width
  664 |           canvas.height = image.height
  665 |           const ctx = canvas.getContext('2d')!
  666 |           ctx.drawImage(image, 0, 0)
  667 |           return [90, 320, 570, 800].map((y) => Array.from(ctx.getImageData(7, y, 1, 1).data).slice(0, 3))
  668 |         }, png.toString('base64'))
  669 |       }
  670 |       const basis = await probe(reference)
  671 |       const actual = await probe(page)
  672 |       for (const [index, channels] of actual.entries()) {
  673 |         for (const [channel, color] of channels.entries()) {
  674 |           expect(
  675 |             Math.abs(color - basis[index][channel]),
  676 |             JSON.stringify({ dark, index, channel, basis, actual }),
  677 |           ).toBeLessThanOrEqual(6)
  678 |         }
  679 |       }
  680 |       if (!dark) {
  681 |         const comparisons = [
  682 |           ['aside', '#admin-sidebar', ['width']],
  683 |           ['article h1', '.directory h1', ['x', 'y']],
  684 |           ['.tabs', '.directory .segments', ['x', 'y', 'width', 'height']],
  685 |           ['.filters input', '.directory .tools .el-input', ['x', 'y', 'width', 'height']],
  686 |           ['#org', '.directory-select--organization button', ['x', 'y', 'width', 'height']],
  687 |           ['table', '.user-table-card', ['x', 'y', 'width']],
  688 |           ['article button.blue', '.page-actions .el-button--primary', ['y', 'height']],
  689 |         ] as const
  690 |         for (const [mock, app, dimensions] of comparisons) {
  691 |           const expected = await reference.locator(mock).first().boundingBox()
  692 |           const received = await page.locator(app).first().boundingBox()
  693 |           expect(expected, mock).not.toBeNull()
  694 |           expect(received, app).not.toBeNull()
  695 |           for (const axis of dimensions) {
  696 |             expect(
  697 |               Math.abs(expected![axis] - received![axis]),
  698 |               mock + ' ' + axis + ' reference=' + expected![axis] + ' actual=' + received![axis],
  699 |             ).toBeLessThanOrEqual(4)
  700 |           }
  701 |         }
  702 |       }
  703 |       const sidebar = page.locator('#admin-sidebar')
  704 |       await expect(sidebar).toHaveCSS('backdrop-filter', 'blur(40px)')
  705 |       await expect(sidebar).toHaveCSS(
  706 |         'background-color',
  707 |         dark ? 'rgba(255, 255, 255, 0.016)' : 'rgba(255, 255, 255, 0.42)',
  708 |       )
  709 |       await expect(page.locator('td .bx-avatar').first()).toHaveCSS(
  710 |         'text-shadow',
  711 |         'rgba(255, 255, 255, 0.52) 0px 1px 1px',
  712 |       )
  713 |     } finally {
  714 |       await reference.close()
  715 |     }
  716 |   }
  717 |   await expect(page.getByRole('row')).toHaveCount(8)
  718 |   await expect(page.getByRole('list', { name: '尚未开放的工作空间模块' })).toContainText('工单管理')
  719 |   const managementNav = page.getByRole('navigation', { name: '管理导航' })
  720 |   await expect(managementNav.getByRole('link')).toHaveText(['调度安排', '用户管理', '故障分类'])
  721 |   await expect(managementNav.getByRole('button', { name: /组织管理|用户管理子菜单|系统管理/ })).toHaveCount(0)
  722 |   await verifyGradient(false)
  723 |   await save('directory')
  724 |   await page.getByRole('button', { name: '通知', exact: true }).click()
  725 |   const notices = page.getByRole('dialog', { name: '通知' })
> 726 |   await expect(notices).toContainText('暂无通知')
      |                         ^ Error: expect(locator).toContainText(expected) failed
  727 |   await expect(notices.getByRole('link', { name: '查看导入记录' })).toHaveCount(0)
  728 |   await expect(notices.locator('.el-dialog__footer')).toHaveCount(0)
  729 |   await page.keyboard.press('Escape')
  730 |   await expect(notices).toBeHidden()
  731 |   await page.getByRole('button', { name: '帮助', exact: true }).click()
  732 |   const help = page.getByRole('dialog', { name: '用户管理帮助' })
  733 |   await expect(help).toContainText('导入请使用 CSV 模板')
  734 |   await help.getByRole('button', { name: '关闭', exact: true }).click()
  735 |   await expect(help).toBeHidden()
  736 |   await page.getByRole('button', { name: '全部用户', exact: true }).press('ArrowRight')
  737 |   await expect(page.getByRole('button', { name: '学生', exact: true })).toBeFocused()
  738 |   await page.getByRole('button', { name: '学生', exact: true }).press('Home')
  739 |   await expect(page.getByRole('row')).toHaveCount(8)
  740 |   const organization = page.getByRole('button', { name: /^组织筛选/ })
  741 |   const searchInMenu = page.getByRole('searchbox', { name: '搜索组织' })
  742 |   const picker = page
  743 |     .locator('.bx-directory-select-popper')
  744 |     .filter({ has: page.getByRole('listbox', { name: '组织筛选' }) })
  745 |   await organization.click()
  746 |   await expect(searchInMenu).toBeFocused()
  747 |   await expect(picker).toHaveCSS('background-color', 'rgba(255, 255, 255, 0.98)')
  748 |   await expect(picker).toHaveCSS('width', '246px')
  749 |   await expect(picker).toHaveCSS('border-radius', '16px')
  750 |   await expect(organization).toHaveCSS('height', '37px')
  751 |   await expect(organization).toHaveCSS('box-shadow', 'rgb(35, 133, 245) 0px 0px 0px 2px')
  752 |   const selectedOrganization = picker.getByRole('option', { name: '全部组织' })
  753 |   await expect(selectedOrganization).toHaveAttribute('aria-selected', 'true')
  754 |   await expect(selectedOrganization).toHaveCSS('background-color', 'rgba(0, 122, 255, 0.09)')
  755 |   await expect(selectedOrganization).toHaveCSS('color', 'rgb(0, 101, 214)')
  756 |   await save('directory-picker-light')
  757 |   await searchInMenu.press('Escape')
  758 |   await expect(picker).toBeHidden()
  759 |   await expect(organization).toBeFocused()
  760 |   await page.getByRole('button', { name: '切换到暗色' }).click()
  761 |   await expect(page.getByRole('button', { name: '切换到亮色' })).toBeEnabled()
  762 |   await verifyGradient(true)
  763 |   await save('night')
  764 |   await organization.click()
  765 |   await expect(searchInMenu).toBeFocused()
  766 |   await expect(picker).toHaveCSS('background-color', 'rgba(40, 45, 57, 0.98)')
  767 |   await expect(selectedOrganization).toHaveCSS('color', 'rgb(180, 218, 255)')
  768 |   await expect(selectedOrganization).toHaveCSS('background-color', 'rgb(37, 69, 108)')
  769 |   await save('directory-picker-dark')
  770 |   await searchInMenu.press('Escape')
  771 |   await page.getByRole('button', { name: '切换到亮色' }).click()
  772 |   await expect(page.getByRole('button', { name: '切换到暗色' })).toBeEnabled()
  773 |   await page.getByRole('button', { name: '学生', exact: true }).click()
  774 |   await expect(page.getByRole('row')).toHaveCount(4)
  775 |   await organization.click()
  776 |   await searchInMenu.fill('计算')
  777 |   await expect(page.getByRole('option', { name: '经济管理学院' })).toBeHidden()
  778 |   await searchInMenu.press('ArrowDown')
  779 |   const computerCollege = page.getByRole('option', { name: '计算机学院' })
  780 |   await expect(computerCollege).toBeFocused()
  781 |   await computerCollege.press('Enter')
  782 |   await expect(organization).toBeFocused()
  783 |   await expect(page.getByRole('row')).toHaveCount(2)
  784 |   await page.getByRole('textbox', { name: '搜索用户' }).fill('无匹配')
  785 |   await page.getByRole('button', { name: '清空筛选' }).click()
  786 |   await expect(page.getByRole('row')).toHaveCount(8)
  787 |   await page.getByRole('main').getByText('10 条 / 页', { exact: true }).click()
  788 |   await page.getByRole('option', { name: '20 条 / 页' }).click()
  789 |   await expect(page.getByRole('main').getByText('20 条 / 页', { exact: true })).toBeVisible()
  790 |   await page.reload()
  791 |   await expect(page.getByRole('main').getByText('20 条 / 页', { exact: true })).toBeVisible()
  792 |   const selectPage = page.getByRole('checkbox', { name: '全选本页' })
  793 |   const selectFirst = page.getByRole('checkbox', { name: '选择林清禾' })
  794 |   const selectBox = page.locator('thead .el-checkbox__inner')
  795 |   const markerOffset = (pseudo: string) =>
  796 |     selectBox.evaluate((box, marker) => {
  797 |       const { width, height } = box.getBoundingClientRect()
  798 |       const frame = getComputedStyle(box)
  799 |       const shape = getComputedStyle(box, marker)
  800 |       return {
  801 |         x: parseFloat(shape.left) + parseFloat(frame.borderLeftWidth) - width / 2,
  802 |         y: parseFloat(shape.top) + parseFloat(frame.borderTopWidth) - height / 2,
  803 |       }
  804 |     }, pseudo)
  805 |   await selectBox.click()
  806 |   await expect(selectPage).toBeChecked()
  807 |   expect(await markerOffset('::after')).toEqual({ x: 0, y: 0 })
  808 |   await selectBox.click()
  809 |   await selectFirst.check()
  810 |   await expect(page.locator('thead .el-checkbox__input')).toHaveClass(/is-indeterminate/)
  811 |   expect((await markerOffset('::before')).y).toBe(0)
  812 |   await selectFirst.uncheck()
  813 |   for (const name of ['林清禾', '周明远', '江文博']) await page.getByRole('checkbox', { name: '选择' + name }).check()
  814 |   await expect(page.getByRole('button', { name: /批量启用/ })).toContainText('1')
  815 |   await expect(page.getByRole('button', { name: /批量禁用/ })).toContainText('2')
  816 |   await save('batch')
  817 |   await page.getByRole('button', { name: '分配角色' }).click()
  818 |   await expect(page.getByRole('button', { name: '确认分配角色' })).toBeDisabled()
  819 |   await page.getByRole('button', { name: '取消', exact: true }).click()
  820 |   await expect(page.getByRole('dialog')).toBeHidden()
  821 |   await page.getByRole('button', { name: '调整组织' }).click()
  822 |   await expect(page.getByRole('button', { name: /^新组织/ })).toBeVisible()
  823 |   await expect(page.getByRole('button', { name: '确认调整组织' })).toBeDisabled()
  824 |   await page.getByRole('button', { name: '取消', exact: true }).click()
  825 |   await expect(page.getByRole('dialog')).toBeHidden()
  826 |   const file = page.waitForEvent('download')
```