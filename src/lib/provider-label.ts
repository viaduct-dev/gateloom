const labels: Record<string, string> = {
  github: "GitHub",
  google: "Google",
  discord: "Discord",
  asana: "Asana",
};

export function providerLabel(tenant: string): string {
  return labels[tenant] ?? tenant;
}
