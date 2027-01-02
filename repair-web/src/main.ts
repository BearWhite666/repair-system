import { createApp } from 'vue'
import { createPinia } from 'pinia'
import ElementPlus from 'element-plus'
import 'element-plus/dist/index.css'
import 'element-plus/theme-chalk/dark/css-vars.css'
import './icons'
import './theme'
import './styles/tokens.css'
import './styles/tailwind.css'
import './styles/element-overrides.css'
import './styles/sliding-selection.css'
import App from './App.vue'
import router from './router'
import { installClientDiagnostics } from '@/diagnostics/clientErrors'
import { slidingSelection } from '@/directives/slidingSelection'

createApp(App)
  .directive('sliding-selection', slidingSelection)
  .use(installClientDiagnostics)
  .use(createPinia())
  .use(router)
  .use(ElementPlus)
  .mount('#app')
