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

export type Role = keyof typeof roles
export const sessionMessage = ref('')
export const localDemo = ref(false)

// 刷新和直接输入地址时，以服务器会话为准。只有无账号模块的演示模式允许实验页面匿名打开。
export async function refreshUser() {
  localDemo.value = false
  try {
    const { data } = await api.get<User>('/users/me')
    me.value = data
  } catch (error) {
    me.value = null
    if (isAxiosError(error) && error.response?.status === 404) localDemo.value = true
    else if (!isAxiosError(error) || error.response?.status !== 401) throw error
  }
  return me.value
}

export async function checkCourse(courseId: number, classId: number) {
  const { data } = await api.get<{userId: number; role: Role; courseId: number; classId: number}>(
    '/classes/'+classId+'/courses/'+courseId+'/access')
  return data
}

export interface ClassOption {
  id: number
  grade: number
  major: string
  name: string
  teacherName: string | null
}

export async function classOptions() {
  const { data } = await api.get<ClassOption[]>('/classes/options')
  return data
}
