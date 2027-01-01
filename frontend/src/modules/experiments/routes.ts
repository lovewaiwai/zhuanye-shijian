import type { RouteRecordRaw } from 'vue-router'
export const experimentRoutes: RouteRecordRaw[] = [
  { path: '/student/experiments', component: () => import('./student/StudentList.vue') },
  { path: '/student/experiments/:id(\\d+)', component: () => import('./student/Workspace.vue'), props: true },
  { path: '/experiments', component: () => import('./Experiments.vue') },
]
