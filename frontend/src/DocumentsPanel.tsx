import { sessionKey } from "./session";
import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import {
  api,
  uploadDocument,
  type Restaurant,
  type RestaurantDocument,
} from "./api";
import { ErrorBox, Notice, useAction } from "./App";
export function DocumentsPanel({
  restaurant: r,
  admin = false,
  onViewed,
}: {
  restaurant: Restaurant;
  admin?: boolean;
  onViewed?: (id: string) => void;
}) {
  const base = `/${admin ? "admin" : "owner"}/restaurants/${r.id}`;
  const q = useQuery({
    queryKey: sessionKey("documents", base),
    queryFn: () => api<RestaurantDocument[]>(base + "/documents"),
  });
  const history = useQuery({
    queryKey: sessionKey("restaurant-history", base),
    queryFn: () =>
      api<
        {
          action: string;
          note: string;
          created_at: string;
          reviewer?: string;
          document_id?: string;
          profile_version?: number;
          profile_snapshot?: string;
        }[]
      >(base + "/history"),
  });
  const a = useAction();
  const [file, setFile] = useState<File>();
  const [progress, setProgress] = useState<number>();
  const [message, setMessage] = useState("");
  return (
    <div className="document-panel">
      <h2>FSSAI document</h2>
      <p className="muted">
        Documents are private to this restaurant owner and platform reviewers.
        Platform approval is a document review, not verification against a
        government registry.
      </p>
      {r.is_demo && (
        <Notice>
          Demo kitchen · no FSSAI document. This sample catalog is read-only
          until a local operator assigns a verified owner. It has no document
          approval.
        </Notice>
      )}
      <ErrorBox error={q.error || history.error || a.error} />
      {message && <Notice>{message}</Notice>}
      {!admin && (
        <form
          className="upload-form"
          onSubmit={(e) => {
            e.preventDefault();
            const f = new FormData(e.currentTarget);
            a.run(async () => {
              setMessage("");
              if (!file) throw new Error("Select a document first.");
              if (!file.size || file.size > 10 * 1024 * 1024)
                throw new Error("Choose a non-empty document up to 10 MB.");
              if (
                !["application/pdf", "image/jpeg", "image/png"].includes(
                  file.type,
                )
              )
                throw new Error("Choose a PDF, JPG or PNG document.");
              f.set("file", file);
              setProgress(0);
              try {
                await uploadDocument(base + "/documents", f, setProgress);
                setMessage("Document uploaded. Submit it for platform review.");
                setFile(undefined);
              } finally {
                setProgress(undefined);
              }
            });
          }}
        >
          <label>
            FSSAI registration/licence number
            <input
              name="fssaiNumber"
              inputMode="numeric"
              pattern="[0-9]{14}"
              minLength={14}
              maxLength={14}
              required
              defaultValue={r.fssai_number}
            />
          </label>
          <label>
            Upload FSSAI document
            <input
              type="file"
              accept=".pdf,.jpg,.jpeg,.png"
              onChange={(e) => setFile(e.target.files?.[0])}
            />
          </label>
          <p className="muted">
            PDF, JPG or PNG · maximum 10 MB · images up to 16 megapixels.
          </p>
          {file && (
            <p>
              {file.name} · {(file.size / 1024).toFixed(0)} KB
            </p>
          )}
          {progress !== undefined && (
            <div role="status">
              <progress
                aria-label="Document upload progress"
                value={progress}
                max={100}
              />
              <span>
                {progress === 100
                  ? "Upload received; validating…"
                  : `Uploading ${progress}%`}
              </span>
            </div>
          )}
          {r.current_document_id && (
            <p className="muted">
              Replacing the document pauses new orders until the new version is
              submitted and approved. Earlier versions stay in the review
              history. Suspension remains in effect.
            </p>
          )}
          <button className="secondary" disabled={a.busy || !file}>
            {a.busy
              ? "Uploading…"
              : r.current_document_id
                ? "Upload replacement document"
                : "Upload document"}
          </button>
        </form>
      )}
      {q.data?.length === 0 && <Notice>No document has been uploaded.</Notice>}
      <div className="document-list">
        {q.data?.map((d) => (
          <article className="document-card" key={d.id}>
            <div>
              <strong>{d.original_name}</strong>
              <small>
                {d.fssai_number} · {(d.byte_size / 1024).toFixed(0)} KB ·{" "}
                {new Date(d.created_at).toLocaleString()}
              </small>
              <span className="status">
                {d.id === r.current_document_id
                  ? "Current version"
                  : "Previous version"}
              </span>
            </div>
            <a
              className="text-link"
              href={`/api/v1/documents/${d.id}${d.media_type.startsWith("image/") ? "?preview=true" : ""}`}
              target="_blank"
              rel="noreferrer"
              onClick={() => onViewed?.(d.id)}
            >
              {d.media_type.startsWith("image/")
                ? "View document"
                : "Download document"}
            </a>
          </article>
        ))}
      </div>
      {!admin && !["APPROVED", "SUSPENDED"].includes(r.status) && (
        <button
          className="button"
          disabled={a.busy || !r.current_document_id}
          onClick={() =>
            a.run(async () => {
              await api(base + "/submit", "POST");
              setMessage("Application submitted for platform review.");
            })
          }
        >
          Submit for review
        </button>
      )}
      <details>
        <summary>Application & document history</summary>
        {history.data?.map((h, i) => (
          <div className="review-entry" key={i}>
            <strong>{h.action.replaceAll("_", " ")}</strong>
            <p>{h.note}</p>
            {h.profile_snapshot &&
              (() => {
                const profile = JSON.parse(h.profile_snapshot) as {
                  name: string;
                  address: string;
                  city: string;
                  phone: string;
                };
                return (
                  <p className="muted">
                    Profile version {h.profile_version}: {profile.name} ·{" "}
                    {profile.address}, {profile.city} · {profile.phone}
                  </p>
                );
              })()}
            <small>
              {h.reviewer || "Migration"} ·{" "}
              {new Date(h.created_at).toLocaleString()}
            </small>
          </div>
        ))}
      </details>
    </div>
  );
}
