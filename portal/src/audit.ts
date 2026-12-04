type Snapshot = Record<string, unknown>;

export function auditSnapshot(value: unknown): Snapshot {
  let decoded = value;
  if (decoded && typeof decoded === "object" && "type" in decoded && "value" in decoded && decoded.type === "jsonb") {
    decoded = decoded.value;
  }
  if (typeof decoded === "string") {
    try { decoded = JSON.parse(decoded); } catch { return { record: decoded }; }
  }
  return decoded && typeof decoded === "object" && !Array.isArray(decoded) ? decoded as Snapshot : {};
}

function fields(value: Snapshot, prefix = ""): Snapshot {
  return Object.fromEntries(Object.entries(value).flatMap(([key, v]) => {
    const path = prefix + key;
    if (v && typeof v === "object" && !Array.isArray(v)) return Object.entries(fields(v as Snapshot, path + "."));
    return [[path, v]];
  }));
}

export function auditChanges(before: unknown, after: unknown) {
  const old = fields(auditSnapshot(before)), next = fields(auditSnapshot(after));
  return [...new Set([...Object.keys(old), ...Object.keys(next)])]
    .filter(key => JSON.stringify(old[key] ?? null) !== JSON.stringify(next[key] ?? null))
    .filter(key => !["id", "rfi_id", "fingerprint", "sha256"].includes(key.split(".").at(-1)!))
    .map(key => ({ key, before: old[key], after: next[key] }));
}

const labels: Record<string, string> = {
  rfi: "Request", inspection: "Inspection", photo: "Photo",
  package_name: "Package", chainage_from: "Chainage from (m)", chainage_to: "Chainage to (m)",
  outcome: "Sync result", locked: "Inspection locked", actor: "Changed by", owner: "Contractor",
  round: "Submission round", assignment_version: "Assignment version", assignmentVersion: "Assignment version",
  gpsTime: "GPS captured", gpsReason: "GPS unavailable reason", deviceTime: "Phone time", device_time: "Phone time",
  received_at: "Server received", finalized_at: "Finalized", submitted_at: "Submitted", updated_at: "Updated",
  accuracy: "GPS accuracy (m)", latitude: "Latitude", longitude: "Longitude", reason: "Rejection reason",
  late: "Synced more than 24 hours later", clock_suspect: "Phone clock needs review", bytes: "File size (bytes)",
};

export function auditLabel(key: string): string {
  const plain = key.replace(/^manifest\./, "");
  return labels[plain] || plain.replace(/_/g, " ").replace(/([a-z])([A-Z])/g, "$1 $2").replace(/^./, c => c.toUpperCase());
}

export function auditValue(key: string, value: unknown): string {
  if (value == null || value === "") return "—";
  if (typeof value === "boolean") return value ? "Yes" : "No";
  if (Array.isArray(value)) {
    if (key.endsWith("photos")) return `${value.length} photo${value.length === 1 ? "" : "s"}`;
    return value.length ? value.map(String).join(", ") : "None";
  }
  if (typeof value === "number" && /accuracy$/.test(key)) return value.toFixed(1);
  if (typeof value === "number" && /(latitude|longitude)$/.test(key)) return value.toFixed(6);
  if (typeof value === "string" && /^\d{4}-\d{2}-\d{2}T/.test(value) && Number.isFinite(Date.parse(value))) return new Date(value).toLocaleString();
  if (key === "outcome") return ({ STAGING: "Waiting for upload", ACCEPTED: "Accepted", CONFLICT: "Conflict" } as Record<string,string>)[String(value)] || String(value);
  return String(value);
}
