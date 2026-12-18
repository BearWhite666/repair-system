import { addIcon } from '@iconify/vue'
import buildings from '@iconify-icons/ph/buildings'
import checkCircle from '@iconify-icons/ph/check-circle'
import devices from '@iconify-icons/ph/devices'
import dotsThree from '@iconify-icons/ph/dots-three'
import eye from '@iconify-icons/ph/eye'
import info from '@iconify-icons/ph/info'
import key from '@iconify-icons/ph/key'
import list from '@iconify-icons/ph/list'
import lockKey from '@iconify-icons/ph/lock-key'
import plus from '@iconify-icons/ph/plus'
import prohibit from '@iconify-icons/ph/prohibit'
import sealCheck from '@iconify-icons/ph/seal-check'
import shieldCheck from '@iconify-icons/ph/shield-check'
import sidebarSimple from '@iconify-icons/ph/sidebar-simple'
import signOut from '@iconify-icons/ph/sign-out'
import squaresFour from '@iconify-icons/ph/squares-four'
import timer from '@iconify-icons/ph/timer'
import tray from '@iconify-icons/ph/tray'
import uploadSimple from '@iconify-icons/ph/upload-simple'
import userCircle from '@iconify-icons/ph/user-circle'
import users from '@iconify-icons/ph/users'
import warningCircle from '@iconify-icons/ph/warning-circle'
import wrench from '@iconify-icons/ph/wrench'

/** Register the project's existing Phosphor icons before rendering, including offline sessions. */
const icons = {
  buildings,
  'check-circle': checkCircle,
  devices,
  'dots-three': dotsThree,
  eye,
  info,
  key,
  list,
  'lock-key': lockKey,
  plus,
  prohibit,
  'seal-check': sealCheck,
  'shield-check': shieldCheck,
  'sidebar-simple': sidebarSimple,
  'sign-out': signOut,
  'squares-four': squaresFour,
  timer,
  tray,
  'upload-simple': uploadSimple,
  'user-circle': userCircle,
  users,
  'warning-circle': warningCircle,
  wrench,
}

for (const [name, data] of Object.entries(icons)) addIcon('ph:' + name, data)
