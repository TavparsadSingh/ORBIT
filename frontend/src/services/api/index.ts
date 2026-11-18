import { env } from '../../config/env'
import { mockApi } from '../mock/mockApi'
import { httpApi } from './httpApi'
import type { OrbitApi } from './orbitApi'

/**
 * Contract-separated API entry point.
 *
 * Components import `{ api }` from here and never know whether requests are
 * served by the in-browser mock (documented contract, default) or the real
 * Spring Boot backend (`VITE_USE_MOCK=false`).
 */
export const api: OrbitApi = env.useMock ? mockApi : httpApi

export type { OrbitApi } from './orbitApi'
