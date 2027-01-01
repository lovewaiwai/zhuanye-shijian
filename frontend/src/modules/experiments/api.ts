import { api } from '../../api'
export const states = { DRAFT: '草稿', SCHEDULED: '未开始', ACTIVE: '进行中', CLOSED: '已截止' }
export const levels = { EASY: '简单', MEDIUM: '中等', HARD: '困难' }
export type Phase = keyof typeof states
export interface Group {
  id: number
  name: string
}
export interface Options {
  teacher: { username: string; demo: boolean }
  courses: (Group & { classes: Group[] })[]
}
export interface TestCase {
  inputData: string
  expectedOutput: string
  score: number
  sample: boolean
}
export interface Form {
  courseId: number
  title: string
  description: string
  inputDescription: string
  outputDescription: string
  difficulty: keyof typeof levels
  startTime: string | null
  endTime: string | null
  totalScore: number
  timeLimitMs: number
  classIds: number[]
  knowledgePointIds: number[]
  cases: TestCase[]
  updatedAt?: string
}
export interface Detail {
  id: number
  form: Form
  status: Phase
  submitted: boolean
}
export interface Summary {
  id: number
  title: string
  course: string
  classes: string
  status: Phase
  difficulty: keyof typeof levels
  endTime: string | null
  caseCount: number
  submitted: number
  students: number
}
const root = '/experiments'
export const experiments = {
  options: () => api.get<Options>(root + '/options'),
  list: (params: object) => api.get<{ items: Summary[]; total: number }>(root, { params }),
  detail: (id: number) => api.get<Detail>(root + '/' + id),
  save: (id: number, body: Form) =>
    id ? api.put<Detail>(root + '/' + id, body) : api.post<Detail>(root, body),
  change: (d: Detail, action: 'publish' | 'withdraw') =>
    api.post<Detail>(root + '/' + d.id + '/' + action, { updatedAt: d.form.updatedAt }),
  remove: (d: Detail) => api.delete(root + '/' + d.id, { data: { updatedAt: d.form.updatedAt } }),
}
