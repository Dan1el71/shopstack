// Vite replaces the static process.env.API_BASE_URL reference below with a
// string literal from vite.config.ts. Jest keeps the normal Node process.env
// path, so both environments use the same lookup without import.meta syntax.
const buildApiBaseUrl = process.env.API_BASE_URL;

const getEnv = (key: string, defaultValue: string): string => {
  if (typeof process !== 'undefined' && process.env?.[key]) {
    return process.env[key]!;
  }

  return defaultValue;
};

/**
 * API origin.
 *
 * The production image serves the SPA and proxies `/api/` from the same origin,
 * so the default is intentionally empty. A deployment that splits the API onto
 * another origin can set VITE_API_BASE_URL (or the legacy VITE_API_URL) at build
 * time; it must never fall back to localhost.
 */
export const API_BASE_URL =
  buildApiBaseUrl !== undefined && buildApiBaseUrl !== 'undefined'
    ? buildApiBaseUrl
    : getEnv('VITE_API_BASE_URL', '') || getEnv('VITE_API_URL', '');

export const STRIPE_PUBLISHABLE_KEY = getEnv('VITE_STRIPE_PUBLISHABLE_KEY', 'pk_test_51Sp6v1KAi7W8OloWy4X1iKCE8ORDVdvoenOB8KlwZUQ4rBPmAwx5Opk9lFfbJW8g1qE4hq0YcWeyjgyBo59pCK1l00fMjzcgJX');
