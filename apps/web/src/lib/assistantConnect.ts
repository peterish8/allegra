/**
 * Pure rules for the /connect page (components/ConnectAssistantPage.tsx), the consent step of the
 * MCP OAuth flow in docs/mcp-contract.md.
 */

/** Only ever send the browser to a web address; the API built it from a registered redirect. */
export function safeRedirect(target: string): string | null {
  try {
    const url = new URL(target);
    return url.protocol === 'https:' || url.protocol === 'http:' ? url.toString() : null;
  } catch {
    return null;
  }
}

/** The sealed request the API put on the address (`/connect?request=…`), or null. */
export function sealedRequestFrom(search: string): string | null {
  const value = new URLSearchParams(search).get('request')?.trim();
  return value && value.length <= 4096 ? value : null;
}
