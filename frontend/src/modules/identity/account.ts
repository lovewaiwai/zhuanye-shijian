import { ref } from 'vue'
import { isAxiosError } from 'axios'
import { api } from '../../api'

export const roles = { ADMIN: '管理员', TEACHER: '教师', STUDENT: '学生' }
export interface User {
  id: number
  username: string
  displayName: string
  email?: string
  role: keyof typeof roles
  enabled: boolean
  mustChange: boolean
}
export const me = ref<User | null>(null)
api.interceptors.response.use(response => response, error => {
  if (error.response?.status === 401) me.value = null
  return Promise.reject(error)
})
export function errorText(e: unknown) {
  if (!isAxiosError(e)) return '操作失败，请稍后重试'
  return e.response?.data?.message || (e.response?.status===400?'请检查输入格式':'请检查服务连接或重新登录')
}