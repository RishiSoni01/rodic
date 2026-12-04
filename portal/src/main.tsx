import React, { useState, useEffect, useRef } from "react";
import { createRoot } from "react-dom/client";
import "./style.css";
import { auditSnapshot, auditChanges, auditLabel, auditValue } from "./audit";
type Rfi = {
  id: string;
  number: number;
  package_name: string;
  chainage_from: number;
  chainage_to: number;
  layer: string;
  description: string;
  status: string;
  revision: number;
  round: number;
  assigned: string;
  locked: boolean;
  overdue: boolean;
  submitted_at: string;
  latitude?: number | null;
  longitude?: number | null;
};
const chain = (n: number) =>
  `${Math.floor(n / 1000)}+${String(n % 1000).padStart(3, "0")}`;
function App() {
  const [auth, setAuth] = useState(""),
    [user, setUser] = useState<any>(null),
    [items, setItems] = useState<Rfi[]>([]),
    [selected, setSelected] = useState<Rfi | null>(null),
    [history, setHistory] = useState<any>(null),
    [referencePhotos, setReferencePhotos] = useState<any[]>([]),
    [error, setError] = useState(""),
    [busy, setBusy] = useState(false),
    [query, setQuery] = useState(""),
    [filter, setFilter] = useState("All requests"),
    [form, setForm] = useState<any>(null),
    [engineers, setEngineers] = useState<any[]>([]),
    [chosen, setChosen] = useState<string[]>([]),
    [message, setMessage] = useState("");
  async function api(
    path: string,
    method = "GET",
    body?: any,
    credential = auth,
  ) {
    const response = await fetch("/api" + path, {
      method,
      headers: {
        Authorization: "Basic " + credential,
        "X-Rodic-Client": "portal",
        ...(body instanceof FormData
          ? {}
          : { "Content-Type": "application/json" }),
      },
      body:
        body === undefined
          ? undefined
          : body instanceof FormData
            ? body
            : JSON.stringify(body),
    });
    if (!response.ok) {
      let data = await response.json().catch(() => null);
      throw Error(
        data?.detail || data?.message || `Request failed (${response.status})`,
      );
    }
    return response.json();
  }
  async function run(fn: () => Promise<void>) {
    setError("");
    setMessage("");
    setBusy(true);
    try {
      await fn();
    } catch (e) {
      setError((e as Error).message);
    } finally {
      setBusy(false);
    }
  }
  async function refresh() {
    setItems(await api("/rfis"));
  }
  async function open(r: Rfi) {
    setHistory(null);
    setReferencePhotos([]);
    const [nextHistory, photos] = await Promise.all([
      api(`/rfis/${r.id}/history`), api(`/rfis/${r.id}/photos`)
    ]);
    if (user.role === "ADMIN") setEngineers(await api("/users"));
    setHistory(nextHistory);
    setReferencePhotos(photos);
    setSelected(r);
    setChosen(JSON.parse(r.assigned));
  }
  useEffect(() => {
    if (auth) run(refresh);
  }, [auth]);
  function edit(r?: Rfi) {
    setForm(
      r
        ? {
            id: r.id,
            packageName: r.package_name,
            chainageFrom: r.chainage_from,
            chainageTo: r.chainage_to,
            layer: r.layer,
            description: r.description,
            revision: r.revision,
            latitude: r.latitude,
            longitude: r.longitude,
          }
        : {
            packageName: "Package 01",
            chainageFrom: 0,
            chainageTo: 0,
            layer: "WMM",
            description: "",
            revision: 0,
          },
    );
  }
  if (!user)
    return (
      <main className="login">
        <section>
          <img src="/rodic.jpeg" alt="Rodic Engineering Passion" />
          <p className="eyebrow">SITE INSPECTION</p>
          <h1>
            Good work starts
            <br />
            with a clear record.
          </h1>
          <p>
            Raise requests. Review inspections.
            <br />
            Keep every site decision accounted for.
          </p>
        </section>
        <form
          onSubmit={(e) => {
            e.preventDefault();
            const d = new FormData(e.currentTarget);
            run(async () => {
              const c = btoa(d.get("username") + ":" + d.get("password"));
              const u = await api("/me", "GET", undefined, c);
              setAuth(c);
              setUser(u);
            });
          }}
        >
          <img
            className="mobile-logo"
            src="/rodic.jpeg"
            alt="Rodic Engineering Passion"
          />
          <h2>Welcome back</h2>
          <p>Sign in to your project workspace.</p>
          <label>
            Username
            <input name="username" required autoComplete="username" />
          </label>
          <label>
            Password
            <input
              name="password"
              type="password"
              required
              autoComplete="current-password"
            />
          </label>
          {error && (
            <p role="alert" className="error">
              {error}
            </p>
          )}
          <button disabled={busy}>Sign in</button>
          <small>For field inspections, use the Rodic Android app.</small>
        </form>
      </main>
    );
  const visible = items.filter(
    (r) =>
      (filter === "All requests" ||
        (filter === "Overdue" && r.overdue) ||
        r.status === filter) &&
      `RFI-${String(r.number).padStart(4, "0")} ${r.number} ${r.package_name} ${r.layer} ${r.description}`
        .toLowerCase()
        .includes(query.trim().toLowerCase()),
  );
  return (
    <div className="shell">
      <aside>
        <img src="/rodic.jpeg" alt="Rodic" />
        <strong>SITE INSPECTION</strong>
        <p className="muted">PROJECT WORKSPACE</p>
        {["All requests", "Submitted", "Overdue", "Approved", "Rejected", "Closed"].map(
          (f) => (
            <button
              className={f === filter ? "nav active" : "nav"}
              key={f}
              onClick={() => setFilter(f)}
            >
              {f}
              <span>
                {f === "All requests"
                  ? items.length
                  : items.filter((r) =>
                      f === "Overdue" ? r.overdue : r.status === f,
                    ).length}
              </span>
            </button>
          ),
        )}
        <footer>
          <b>{user.name}</b>
          <small>{user.role.toLowerCase()}</small>
          <button
            className="quiet"
            disabled={busy}
            onClick={() => {
              setAuth("");
              setUser(null);
              setItems([]);
              setSelected(null);
              setHistory(null);
              setReferencePhotos([]);
              setForm(null);
              setQuery("");
              setFilter("All requests");
              setError("");
              setMessage("");
            }}
          >
            Sign out
          </button>
        </footer>
      </aside>
      <main className="workspace">
        <header>
          <div>
            <p className="eyebrow">RODIC / QUALITY & INSPECTIONS</p>
            <h1>{filter}</h1>
            <p className="muted">A clear view of work awaiting inspection.</p>
          </div>
          <div>
            <button
              className="quiet"
              disabled={busy}
              onClick={() => run(refresh)}
            >
              Refresh
            </button>
            {user.role === "CONTRACTOR" && (
              <button onClick={() => edit()}>New request</button>
            )}
          </div>
        </header>
        <div className="summary">
          <div>
            <strong>
              {items.filter((r) => r.status === "Submitted").length}
            </strong>
            <span>Awaiting inspection</span>
          </div>
          <div>
            <strong>{items.filter((r) => r.overdue).length}</strong>
            <span>Overdue · more than 48 hours</span>
          </div>
          <div>
            <strong>
              {items.filter((r) => r.status === "Approved").length}
            </strong>
            <span>Approved</span>
          </div>
        </div>
        {error && (
          <p className="error" role="alert">
            {error}
          </p>
        )}
        {message && <p role="status">{message}</p>}
        <div className="table">
          <div className="toolbar">
            <h2>Inspection requests</h2>
            <input
              aria-label="Search requests"
              placeholder="Search RFI, package or layer"
              value={query}
              onChange={(e) => setQuery(e.target.value)}
            />
          </div>
          <div className="scroll">
            <table>
              <thead>
                <tr>
                  <th>Request</th>
                  <th>Location</th>
                  <th>Layer</th>
                  <th>Status</th>
                  <th>Submitted</th>
                  <th></th>
                </tr>
              </thead>
              <tbody>
                {visible.map((r) => (
                  <tr key={r.id}>
                    <td>
                      <b>RFI-{String(r.number).padStart(4, "0")}</b>
                      <small>{r.package_name}</small>
                    </td>
                    <td>
                      {chain(r.chainage_from)}–{chain(r.chainage_to)}
                    </td>
                    <td>{r.layer}</td>
                    <td>
                      <span className={`badge ${r.status}`}>{r.status}</span>
                      {r.overdue && <small className="overdue">Overdue</small>}
                    </td>
                    <td>
                      {r.submitted_at
                        ? new Date(r.submitted_at).toLocaleDateString()
                        : "Not submitted"}
                    </td>
                    <td>
                      <button
                        className="quiet"
                        disabled={busy}
                        onClick={() => run(() => open(r))}
                      >
                        View
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          {!visible.length && (
            <p className="empty">No requests match this view.</p>
          )}
        </div>
        <p className="muted footnote">
          Offline inspections appear here after the engineer’s device
          synchronizes.
        </p>
      </main>
      {selected && (
        <Dialog className="drawer" label="Request details" onClose={() => setSelected(null)}>
            <button className="close quiet" onClick={() => setSelected(null)}>
              Close
            </button>
            <p className="eyebrow">{selected.package_name}</p>
            <h2>RFI-{String(selected.number).padStart(4, "0")}</h2>
            <span className={`badge ${selected.status}`}>
              {selected.status}
            </span>
            <h3>
              {chain(selected.chainage_from)}–{chain(selected.chainage_to)} ·{" "}
              {selected.layer}
            </h3>
            <p>{selected.description}</p>
            {error && <p role="alert" className="error">{error}</p>}
            {referencePhotos.length > 0 && <>
              <h3>Contractor photos</h3>
              <div className="photos">{referencePhotos.map(p => <Evidence key={p.id} id={p.id} auth={auth} />)}</div>
            </>}
            <p className="muted">
              Revision {selected.revision} · Submission {selected.round}
              {selected.locked ? " · Inspection locked" : ""}
            </p>
            {selected.status === "Closed" ? (
              <p role="status" className="error">Closed — resubmission limit reached. The third rejection is final.</p>
            ) : (
              <p className="muted">Variant D · {Math.min(2, Math.max(0, selected.round - 1))} of 2 resubmissions used.
                {selected.status === "Submitted" && selected.round >= 3 ? " Final inspection opportunity: rejection will close this request." : ""}
              </p>
            )}
            {user.role === "CONTRACTOR" && (
              <div className="actions">
                {((["Draft", "Submitted"].includes(selected.status) &&
                  !selected.locked) ||
                  selected.status === "Rejected") && (
                  <button className="quiet" onClick={() => edit(selected)}>
                    {selected.status === "Rejected"
                      ? "Correct request"
                      : "Edit request"}
                  </button>
                )}
                {selected.status === "Draft" && (
                  <button
                    disabled={busy}
                    onClick={() =>
                      run(async () => {
                        await api(`/rfis/${selected.id}/submit`, "POST");
                        await refresh();
                        setSelected(null);
                      })
                    }
                  >
                    Submit for inspection
                  </button>
                )}
                {!selected.locked &&
                  ["Draft", "Submitted"].includes(selected.status) && (
                    <label className="upload">
                      Add photo
                      <input
                        type="file"
                        disabled={busy}
                        accept="image/jpeg,image/png"
                        onChange={(e) => {
                          const f = e.target.files?.[0];
                          if (f)
                            run(async () => {
                              const body = new FormData();
                              body.append("file", f);
                              await api(
                                `/rfis/${selected.id}/photos/${crypto.randomUUID()}`,
                                "PUT",
                                body,
                              );
                              await refresh();
                              setSelected(null);
                              setMessage(
                                "Photo saved. Request revision updated.",
                              );
                            });
                        }}
                      />
                    </label>
                  )}
              </div>
            )}
            {user.role === "ADMIN" && selected.status !== "Closed" && (
              <section>
                <h3>Assigned engineers</h3>
                {engineers.map((e) => (
                  <label key={e.id} className="check">
                    <input
                      type="checkbox"
                      checked={chosen.includes(e.id)}
                      onChange={() =>
                        setChosen(
                          chosen.includes(e.id)
                            ? chosen.filter((id) => id !== e.id)
                            : [...chosen, e.id],
                        )
                      }
                    />
                    {e.name}
                  </label>
                ))}
                <button
                  disabled={busy || !chosen.length}
                  onClick={() =>
                    run(async () => {
                      await api(`/rfis/${selected.id}/assign`, "POST", chosen);
                      await refresh();
                      setSelected(null);
                    })
                  }
                >
                  Save assignment
                </button>
              </section>
            )}
            <h3>Inspection evidence</h3>
            {history?.inspections.map((i: any) => {
              const m = JSON.parse(i.manifest);
              return (
                <article key={i.id}>
                  <b>
                    {m.decision} · {i.outcome}
                  </b>
                  <small>Inspection ID: <code>{i.id}</code></small>
                  <small>{m.photos.length} attached photos · Submission {m.round}</small>
                  {m.notes && <p>{m.notes}</p>}
                  {m.reason && <p><strong>Decision reason:</strong> {m.reason}</p>}
                  {Number.isFinite(m.latitude) && Number.isFinite(m.longitude) ? (
                    <p>
                      <strong>GPS location:</strong> {m.latitude.toFixed(6)}, {m.longitude.toFixed(6)}
                      <br />
                      <strong>Accuracy:</strong>{" "}
                      {Number.isFinite(m.accuracy) ? `±${m.accuracy.toFixed(1)} m` : "Not recorded"}
                      <br />
                      <strong>GPS captured:</strong>{" "}
                      {m.gpsTime && Number.isFinite(Date.parse(m.gpsTime))
                        ? new Date(m.gpsTime).toLocaleString()
                        : "Not recorded"}
                    </p>
                  ) : (
                    <p><strong>GPS unavailable:</strong> {m.gpsReason || "No reason recorded"}</p>
                  )}
                  {i.message && <p className="error">{i.message}</p>}
                  <small>
                    {i.actor} · Phone:{" "}
                    {new Date(i.device_time).toLocaleString()}
                    <br />
                    Received: {new Date(i.received_at).toLocaleString()}
                    {i.finalized_at && <><br />Finalized: {new Date(i.finalized_at).toLocaleString()}</>}
                  </small>
                  {i.late && (
                    <p className="overdue">Synced more than 24 hours later</p>
                  )}
                  {i.clock_suspect && (
                    <p className="overdue">Phone clock needs review</p>
                  )}
                  <div className="photos">
                    {m.photos.map((p: any) => (
                      <Evidence key={p.id} id={p.id} auth={auth} />
                    ))}
                  </div>
                </article>
              );
            })}
            {history?.inspections.length === 0 && (
              <p className="muted">No synchronized inspection yet.</p>
            )}
            <h3>Audit history</h3>
            {history?.audit.map((a: any) => (
              <details key={a.id}>
                <summary>
                  {a.actor} · {auditLabel(a.entity)} {a.action === "INSERT" ? "created" : "updated"} ·{" "}
                  {new Date(a.occurred_at).toLocaleString()}
                </summary>
                <div className="audit-scroll">
                  <table className="audit-changes" aria-label="Audit changes">
                    <thead><tr><th scope="col">Field</th><th scope="col">Before</th><th scope="col">After</th></tr></thead>
                    <tbody>{auditChanges(a.old_value, a.new_value).map(change => (
                      <tr key={change.key}><th scope="row">{auditLabel(change.key)}</th><td>{auditValue(change.key, change.before)}</td><td>{auditValue(change.key, change.after)}</td></tr>
                    ))}</tbody>
                  </table>
                </div>
                <details className="audit-technical">
                  <summary>Technical details</summary>
                  <pre>{JSON.stringify({ before: auditSnapshot(a.old_value), after: auditSnapshot(a.new_value) }, null, 2)}</pre>
                </details>
              </details>
            ))}
        </Dialog>
      )}
      {form && (
        <Dialog className="modal" label="Edit inspection request" onClose={() => setForm(null)}>
          <form
            onSubmit={(e) => {
              e.preventDefault();
              run(async () => {
                await api(
                  "/rfis" + (form.id ? "/" + form.id : ""),
                  form.id ? "PUT" : "POST",
                  form,
                );
                setForm(null);
                setSelected(null);
                await refresh();
              });
            }}
          >
            <h2>{form.id ? "Edit request" : "New inspection request"}</h2>
            {["packageName", "chainageFrom", "chainageTo", "description"].map(
              (key) => (
                <label key={key}>
                  {
                    (
                      {
                        packageName: "Package",
                        chainageFrom: "Chainage from (metres)",
                        chainageTo: "Chainage to (metres)",
                        description: "Work description",
                      } as any
                    )[key]
                  }
                  <input
                    required
                    type={key.startsWith("chainage") ? "number" : "text"}
                    min="0"
                    value={form[key]}
                    onChange={(e) =>
                      setForm({
                        ...form,
                        [key]: key.startsWith("chainage")
                          ? Number(e.target.value)
                          : e.target.value,
                      })
                    }
                  />
                </label>
              ),
            )}
            <label>
              Layer
              <select
                value={form.layer}
                onChange={(e) => setForm({ ...form, layer: e.target.value })}
              >
                {["Embankment", "Subgrade", "GSB", "WMM", "DBM", "BC"].map(
                  (l) => (
                    <option key={l}>{l}</option>
                  ),
                )}
              </select>
            </label>
            {error && <p className="error">{error}</p>}
            <div className="actions">
              <button
                type="button"
                className="quiet"
                onClick={() => setForm(null)}
              >
                Cancel
              </button>
              <button disabled={busy}>Save draft</button>
            </div>
          </form>
        </Dialog>
      )}
    </div>
  );
}
function Dialog({ className, label, onClose, children }: { className: string; label: string; onClose: () => void; children: React.ReactNode }) {
  const ref = useRef<HTMLDialogElement>(null);
  useEffect(() => {
    const element = ref.current!;
    element.showModal();
    return () => element.close();
  }, []);
  return <dialog ref={ref} className={className} aria-label={label} onCancel={e => { e.preventDefault(); onClose(); }}>{children}</dialog>;
}
function Evidence({ id, auth }: { id: string; auth: string }) {
  const [url, setUrl] = useState("");
  useEffect(() => {
    let u = "";
    const controller = new AbortController();
    setUrl("");
    fetch("/api/photos/" + id, { headers: { Authorization: "Basic " + auth }, signal: controller.signal })
      .then((r) => {
        if (!r.ok) throw Error();
        return r.blob();
      })
      .then((b) => {
        if (controller.signal.aborted) return;
        u = URL.createObjectURL(b);
        setUrl(u);
      })
      .catch(() => {});
    return () => {
      controller.abort();
      if (u) URL.revokeObjectURL(u);
    };
  }, [id, auth]);
  return url ? (
    <a href={url} target="_blank" rel="noreferrer">
      <img src={url} alt="Inspection evidence" />
    </a>
  ) : (
    <span>Photo unavailable</span>
  );
}
createRoot(document.getElementById("root")!).render(<App />);
