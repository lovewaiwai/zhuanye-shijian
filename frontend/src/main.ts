import { createApp } from 'vue'
import { createPinia } from 'pinia'
import { createRouter, createWebHistory } from 'vue-router'
import App from './App.vue'
import Home from './Home.vue'
import { experimentRoutes } from './modules/experiments/routes'

const router = createRouter({
  history: createWebHistory(),
  routes: [{ path: '/', component: Home }, ...experimentRoutes]
})
createApp(App).use(createPinia()).use(router).mount('#app')
