import { test as base, type BrowserContext, type Page } from '@playwright/test'
import { signIn, type Actor } from '../helpers/system'

export const test = base.extend<{ actor: (who: Actor) => Promise<Page> }>({
  actor: async ({ browser, baseURL }, use) => {
    const contexts: BrowserContext[] = []
    try {
      await use(async (who) => {
        const context = await browser.newContext({ baseURL })
        contexts.push(context)
        const page = await context.newPage()
        await signIn(page, who)
        return page
      })
    } finally {
      await Promise.all(contexts.map((context) => context.close()))
    }
  },
})
