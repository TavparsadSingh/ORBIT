/**
 * Mock mode detection for ORBIT frontend.
 * 
 * VITE_USE_MOCK=true (default) → in-browser mock API simulation.
 * VITE_USE_MOCK=false → real backend API integration.
 * 
 * Components should use isMockMode() to visibly separate mock-mode
 * controls from live operation, ensuring the operator always knows
 * which mode they are running in.
 */
export function isMockMode(): boolean {
  // Runtime check: if the global __MOCK_MODE__ is set (by test env or SSR),
  // use that; otherwise fall back to the VITE env config.
  if (typeof __MOCK_MODE__ !== 'undefined') {
    return __MOCK_MODE__
  }
  // Client-side: read the Vite env variable that was injected at build time.
  if (typeof import.meta !== 'undefined' && import.meta.env) {
    const useMock = import.meta.env.VITE_USE_MOCK
    if (useMock !== undefined && useMock !== '') {
      return useMock === 'true'
    }
  }
  // Default to mock mode for development / backward compatibility.
  return true
}

export default isMockMode