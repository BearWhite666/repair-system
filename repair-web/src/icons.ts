import pencilSimple from '@iconify-icons/ph/pencil-simple'
import magnifyingGlass from '@iconify-icons/ph/magnifying-glass'
import slidersHorizontal from '@iconify-icons/ph/sliders-horizontal'
import downloadSimple from '@iconify-icons/ph/download-simple'
import xCircle from '@iconify-icons/ph/x-circle'
import fileCsv from '@iconify-icons/ph/file-csv'
import caretDown from '@iconify-icons/ph/caret-down'
import caretRight from '@iconify-icons/ph/caret-right'
import calendarBlank from '@iconify-icons/ph/calendar-blank'
import clipboardText from '@iconify-icons/ph/clipboard-text'
import check from '@iconify-icons/ph/check'
import clock from '@iconify-icons/ph/clock'
import arrowLeft from '@iconify-icons/ph/arrow-left'
import arrowClockwise from '@iconify-icons/ph/arrow-clockwise'
import arrowsClockwise from '@iconify-icons/ph/arrows-clockwise'
import arrowCounterClockwise from '@iconify-icons/ph/arrow-counter-clockwise'
import bell from '@iconify-icons/ph/bell'
import question from '@iconify-icons/ph/question'
import sun from '@iconify-icons/ph/sun'
import moon from '@iconify-icons/ph/moon'
import { addIcon } from '@iconify/vue'
import buildings from '@iconify-icons/ph/buildings'
import checkCircle from '@iconify-icons/ph/check-circle'
import devices from '@iconify-icons/ph/devices'
import dotsThree from '@iconify-icons/ph/dots-three'
import bookOpenText from '@iconify-icons/ph/book-open-text'
import chartBar from '@iconify-icons/ph/chart-bar'
import database from '@iconify-icons/ph/database'
import notePencil from '@iconify-icons/ph/note-pencil'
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
import trash from '@iconify-icons/ph/trash'
import uploadSimple from '@iconify-icons/ph/upload-simple'
import chatCircleText from '@iconify-icons/ph/chat-circle-text'
import copy from '@iconify-icons/ph/copy'
import fadersHorizontal from '@iconify-icons/ph/faders-horizontal'
import hash from '@iconify-icons/ph/hash'
import user from '@iconify-icons/ph/user'
import userCircle from '@iconify-icons/ph/user-circle'
import userPlus from '@iconify-icons/ph/user-plus'
import users from '@iconify-icons/ph/users'
import warningCircle from '@iconify-icons/ph/warning-circle'
import wrench from '@iconify-icons/ph/wrench'
import arrowRight from '@iconify-icons/ph/arrow-right'
import caretUp from '@iconify-icons/ph/caret-up'
import shield from '@iconify-icons/ph/shield'
import sparkleFill from '@iconify-icons/ph/sparkle-fill'
import warning from '@iconify-icons/ph/warning'
import cloudSlash from '@iconify-icons/ph/cloud-slash'
import fileText from '@iconify-icons/ph/file-text'
import folderOpen from '@iconify-icons/ph/folder-open'

/** Register the project's existing Phosphor icons before rendering, including offline sessions. */
import house from '@iconify-icons/ph/house'
import chat from '@iconify-icons/ph/chat-circle-dots'
import toolbox from '@iconify-icons/ph/toolbox'
import pulse from '@iconify-icons/ph/pulse'
const icons = {
  house,
  'chat-circle-dots': chat,
  toolbox,
  pulse,
  'pencil-simple': pencilSimple,
  'magnifying-glass': magnifyingGlass,
  'sliders-horizontal': slidersHorizontal,
  'download-simple': downloadSimple,
  'x-circle': xCircle,
  'file-csv': fileCsv,
  'caret-down': caretDown,
  'caret-right': caretRight,
  'calendar-blank': calendarBlank,
  'clipboard-text': clipboardText,
  check,
  clock,
  'arrow-left': arrowLeft,
  'arrow-clockwise': arrowClockwise,
  'arrows-clockwise': arrowsClockwise,
  'arrow-counter-clockwise': arrowCounterClockwise,
  bell: bell,
  question: question,
  sun,
  moon,
  buildings,
  'check-circle': checkCircle,
  devices,
  'dots-three': dotsThree,
  'book-open-text': bookOpenText,
  'chart-bar': chartBar,
  database,
  'note-pencil': notePencil,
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
  trash,
  'upload-simple': uploadSimple,
  'chat-circle-text': chatCircleText,
  copy,
  'faders-horizontal': fadersHorizontal,
  hash,
  user,
  'user-circle': userCircle,
  'user-plus': userPlus,
  users,
  'warning-circle': warningCircle,
  wrench,
  'arrow-right': arrowRight,
  'caret-up': caretUp,
  shield,
  'sparkle-fill': sparkleFill,
  warning,
  'cloud-slash': cloudSlash,
  'file-text': fileText,
  'folder-open': folderOpen,
}

for (const [name, data] of Object.entries(icons)) addIcon('ph:' + name, data)
