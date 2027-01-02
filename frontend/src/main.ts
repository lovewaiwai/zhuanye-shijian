import { createApp } from 'vue'
import { createPinia } from 'pinia'
import { createRouter, createWebHistory } from 'vue-router'
import App from './App.vue'
import Home from './Home.vue'
import { experimentRoutes } from './modules/experiments/routes'
import { refreshUser, localDemo, sessionMessage, errorText, type Role } from './modules/identity/account'

declare module 'vue-router' {
  interface RouteMeta {
    roles?: Role[]
    menuTitle?: string
    localExperiment?: boolean
  }
}

const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/', component: Home },
    ...experimentRoutes.map(route => ({
      ...route,
      meta: {
        ...route.meta,
        localExperiment: true,
        roles: (route.path.startsWith('/student/') ? ['STUDENT'] : ['TEACHER']) as Role[]
      }
    }))
  ]
})

router.beforeEach(async to => {
  if (!to.meta.roles) return true
  try {
    const user = await refreshUser()
    if (localDemo.value && to.meta.localExperiment) return true
    if (!user) sessionMessage.value = '请登录后打开该页面'
    else if (user.mustChange) sessionMessage.value = '请先修改初始密码'
    else if (!to.meta.roles.includes(user.role)) sessionMessage.value = '当前身份无权打开该页面'
    else return true
  } catch (e) { sessionMessage.value = errorText(e) }
  return { path: '/', replace: true }
})

createApp(App).use(createPinia()).use(router).mount('#app')
