import { createApp } from 'vue'
import { createPinia } from 'pinia'
import ElementPlus from 'element-plus'
import 'element-plus/dist/index.css'
import * as ElementPlusIconsVue from '@element-plus/icons-vue'
// 品牌显示字体(站酷庆科黄油体,自托管分片子集,按需加载)
import '@fontsource/zcool-qingke-huangyou'

import App from './App.vue'
import router from './router'
import './style.css'

const app = createApp(App)

// 图标全局注册,模板里可直接写 <el-icon><User /></el-icon>
for (const [name, component] of Object.entries(ElementPlusIconsVue)) {
  app.component(name, component)
}

app.use(createPinia())
app.use(router)
app.use(ElementPlus)
app.mount('#app')
