import { createClient, SupabaseClient } from '@supabase/supabase-js';
import type { Database } from './types';

function normalizeLocalSupabaseUrl(configuredUrl: string | undefined): string | undefined {
  if (!configuredUrl || typeof window === "undefined") {
    return configuredUrl;
  }

  try {
    const url = new URL(configuredUrl);
    const localHostnames = new Set(["localhost", "127.0.0.1", "::1", "[::1]"]);
    if (localHostnames.has(url.hostname) && !localHostnames.has(window.location.hostname)) {
      url.hostname = window.location.hostname;
    }
    return url.toString().replace(/\/$/, "");
  } catch {
    return configuredUrl;
  }
}

// Try to get config from environment variables first (local development)
const SUPABASE_URL = normalizeLocalSupabaseUrl(import.meta.env.VITE_SUPABASE_URL);
const SUPABASE_PUBLISHABLE_KEY = import.meta.env.VITE_SUPABASE_PUBLISHABLE_KEY;

// Check if we have local config
const hasLocalConfig = Boolean(SUPABASE_URL && SUPABASE_PUBLISHABLE_KEY);
const isDebugLoggingEnabled = import.meta.env.DEV;

function debugLog(...args: unknown[]) {
  if (isDebugLoggingEnabled) {
    console.debug(...args);
  }
}

function debugError(...args: unknown[]) {
  if (isDebugLoggingEnabled) {
    console.error(...args);
  }
}

/**
 * Create Supabase client with the given config.
 */
function createSupabaseClient(url: string, key: string): SupabaseClient<Database> {
  return createClient<Database>(url, key, {
    auth: {
      storage: localStorage,
      persistSession: true,
      autoRefreshToken: true,
    }
  });
}

// Singleton instance - initialize immediately if we have local config
let supabaseInstance: SupabaseClient<Database> | null = hasLocalConfig
  ? createSupabaseClient(SUPABASE_URL!, SUPABASE_PUBLISHABLE_KEY!)
  : null;
let initPromise: Promise<SupabaseClient<Database>> | null = null;

/**
 * Initialize Supabase client.
 * - Uses env vars if available (local development)
 * - Otherwise fetches config from backend (production)
 */
export async function initSupabase(): Promise<SupabaseClient<Database>> {
  // Return existing instance if already initialized
  if (supabaseInstance) {
    return supabaseInstance;
  }

  // Return existing promise if initialization is in progress
  if (initPromise) {
    return initPromise;
  }

  initPromise = (async () => {
    // Use local config if available (already initialized above)
    if (hasLocalConfig && supabaseInstance) {
      debugLog("[Supabase] Using local environment configuration");
      return supabaseInstance;
    }

    // Fetch config from backend
    debugLog("[Supabase] Fetching configuration from backend...");
    try {
      // Import dynamically to avoid circular dependency
      const { fetchSupabaseConfig } = await import('@/lib/graphql');
      const config = await fetchSupabaseConfig();

      debugLog("[Supabase] Configuration received, initializing client");
      supabaseInstance = createSupabaseClient(config.url, config.anonKey);
      return supabaseInstance;
    } catch (error) {
      debugError("[Supabase] Failed to fetch configuration:", error);
      throw new Error(
        'Failed to initialize Supabase. Make sure the backend is running and configured.'
      );
    }
  })().finally(() => {
    // Share only in-flight requests; a failed attempt must not prevent retries.
    initPromise = null;
  });

  return initPromise;
}

/**
 * Get the Supabase client synchronously.
 * Throws if not initialized - call initSupabase() first.
 */
export function getSupabase(): SupabaseClient<Database> {
  if (!supabaseInstance) {
    throw new Error('Supabase not initialized. Call initSupabase() first.');
  }
  return supabaseInstance;
}

// Export configuration status
export const supabaseConfigured = hasLocalConfig;
