import { createApp } from 'vue'
import { createPinia } from 'pinia'
import 'element-plus/theme-chalk/base.css'
import 'element-plus/theme-chalk/el-button.css'
import 'element-plus/theme-chalk/el-tag.css'
import './tableActions.css'
import './workspaceToolbar.css'
import './workspaceChoices.css'
import App from './App.vue'

createApp(App).use(createPinia()).mount('#app')
