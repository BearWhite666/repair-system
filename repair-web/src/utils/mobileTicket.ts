import bulb from '@iconify-icons/ph/lightbulb'
import drop from '@iconify-icons/ph/drop'
import wifi from '@iconify-icons/ph/wifi-high'
import windowIcon from '@iconify-icons/ph/squares-four'
import wrench from '@iconify-icons/ph/wrench'

/** Visual classification only; the server's actual category and ticket state are unchanged. */
export function mobileCategoryIcon(category: string) {
  if (/照明|灯/.test(category)) return bulb
  if (/水|管道/.test(category)) return drop
  if (/网络/.test(category)) return wifi
  if (/门窗/.test(category)) return windowIcon
  return wrench
}
