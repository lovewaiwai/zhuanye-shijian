import axios from 'axios'

export const api = axios.create({ baseURL: '/api', headers: { 'X-Teaching': '1' }, timeout: 10000 })