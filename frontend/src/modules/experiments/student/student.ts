import { api } from '../../../api'
import { isAxiosError } from 'axios'
import type { Phase, levels } from '../api'

interface Student {
  id: number
  demo: boolean
}
export interface Task {
  id: number
  title: string
  course: string
  difficulty: keyof typeof levels
  status: Phase
  startTime: string
  endTime: string
  totalScore: number
  bestScore: number | null
  attempts: number
  timeLimitMs: number
  memoryLimitMb: number
}
export interface Problem {
  task: Task
  student: Student
  description: string
  inputDescription: string
  outputDescription: string
  knowledgePointIds: number[]
  samples: { inputData: string; expectedOutput: string }[]
}
export interface Attempt {
  id: number
  status: string
  score: number | null
  totalScore: number
  passedCount: number
  totalCount: number
  submittedAt: string
}
export interface Report {
  attempt: Attempt
  sourceCode: string
  message: string | null
  cases: {
    number: number
    sample: boolean
    status: string
    score: number
    maxScore: number
    ms: number
    output: string | null
    error: string | null
  }[]
}
export interface Output {
  status: string
  ms: number
  stdout: string
  stderr: string
}
const base = '/student/experiments'
export const studentApi = {
  list: () => api.get<{ student: Student; items: Task[] }>(base),
  problem: (id: string) => api.get<Problem>(base + '/' + id),
  history: (id: string) => api.get<Attempt[]>(base + '/' + id + '/submissions'),
  result: (id: string, n: number) => api.get<Report>(base + '/' + id + '/submissions/' + n),
  run: (id: string, sourceCode: string, stdin: string) =>
    api.post<Output>(base + '/' + id + '/runs', { sourceCode, stdin }, { timeout: 75000 }),
  submit: (id: string, sourceCode: string) =>
    api.post<{ id: number }>(base + '/' + id + '/submissions', { sourceCode }),
}
export const verdict: Record<string, string> = {
  PENDING: '排队中',
  JUDGING: '评测中',
  OK: '运行成功',
  AC: '全部通过',
  WA: '答案错误',
  CE: '编译错误',
  RE: '运行错误',
  TLE: '运行超时',
  OLE: '输出超限',
  MLE: '内存超限',
  SE: '评测异常',
  COMPILE_TIMEOUT: '编译超时',
}
export const pending = (s: string) => s === 'PENDING' || s === 'JUDGING'
export function date(s: string) {
  const d = new Date(s)
  return (
    d.getFullYear() +
    '-' +
    [d.getMonth() + 1, d.getDate()].map((i) => String(i).padStart(2, '0')).join('-') +
    ' ' +
    d.toTimeString().slice(0, 5)
  )
}
export function failure(e: unknown) {
  return (isAxiosError(e) && e.response?.data?.message) || '连接失败，请检查后端是否启动后再试'
}
