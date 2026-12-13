"use client";

import { useState, type FormEvent } from "react";

import { exportAccount, importAccount, type ImportReport } from "@mimos/api-client";

import { BusyLabel } from "@/components/busy-label";
import { useAuth } from "@/components/auth-provider";
import { PageHeader } from "@/components/page-header";
import { SignInPrompt } from "@/components/sign-in-prompt";
import { exportFileName, importSummary, parseExportFile } from "@/lib/account-data";
import { apiClient } from "@/lib/api";

/**
 * Your data, portable (ADR-0011): download everything as one file, and
 * restore such a file into an empty account, here or on another Mimos.
 */
export default function AccountPage() {
  const { user } = useAuth();
  const [exporting, setExporting] = useState(false);
  const [exportError, setExportError] = useState<string | null>(null);
  const [file, setFile] = useState<File | null>(null);
  const [importing, setImporting] = useState(false);
  const [importError, setImportError] = useState<string | null>(null);
  const [report, setReport] = useState<ImportReport | null>(null);

  if (!user) {
    return (
      <>
        <PageHeader title="Your data" />
        <SignInPrompt>Sign in to use Mimos.</SignInPrompt>
      </>
    );
  }

  const download = async () => {
    setExporting(true);
    const result = await exportAccount({ client: apiClient });
    setExporting(false);
    if (result.error || !result.data) {
      setExportError("Could not export your data.");
      return;
    }
    setExportError(null);
    const blob = new Blob([JSON.stringify(result.data, null, 2)], { type: "application/json" });
    const url = URL.createObjectURL(blob);
    const link = document.createElement("a");
    link.href = url;
    link.download = exportFileName(result.data.exportedAt);
    link.click();
    URL.revokeObjectURL(url);
  };

  const restore = async (event: FormEvent) => {
    event.preventDefault();
    if (!file) {
      return;
    }
    setReport(null);
    const parsed = parseExportFile(await file.text());
    if (!parsed.ok) {
      setImportError(parsed.error);
      return;
    }
    setImporting(true);
    const result = await importAccount({ client: apiClient, body: parsed.document });
    setImporting(false);
    if (result.error || !result.data) {
      const problem = result.error as { detail?: string } | undefined;
      setImportError(problem?.detail ?? "Could not import the file.");
      return;
    }
    setImportError(null);
    setReport(result.data);
  };

  return (
    <>
      <PageHeader eyebrow="Account" title="Your data" />

      <section className="card" aria-labelledby="export-heading">
        <h2 id="export-heading">Export</h2>
        <p>
          Download your recipes, plans, shopping lists, log, fuel settings, and training as one file. In a shared
          household it holds the household&apos;s recipes and lists, but only your meals and your own log. Import it
          into a new account, here or on another server.
        </p>
        {exportError && (
          <p className="card error" role="alert">
            {exportError}
          </p>
        )}
        <button type="button" className="button" onClick={() => void download()} disabled={exporting}>
          <BusyLabel busy={exporting} working="Exporting…" idle="Download" />
        </button>
      </section>

      <section className="card" aria-labelledby="import-heading">
        <h2 id="import-heading">Import</h2>
        <p>
          Restore an export into this account. The account must be empty: no recipes, own ingredients, plans, shopping
          lists, logged meals, fuel settings, or training. Nothing is overwritten.
        </p>
        <form onSubmit={(event) => void restore(event)}>
          <label>
            Export file
            <input
              type="file"
              accept=".json,application/json"
              onChange={(event) => {
                setFile(event.target.files?.[0] ?? null);
                setImportError(null);
                setReport(null);
              }}
            />
          </label>
          {importError && (
            <p className="card error" role="alert">
              {importError}
            </p>
          )}
          {report && (
            <div className="card ok" role="status">
              <p>{importSummary(report)}</p>
              {report.warnings.length > 0 && (
                <ul>
                  {report.warnings.map((warning) => (
                    <li key={warning}>{warning}</li>
                  ))}
                </ul>
              )}
            </div>
          )}
          <p>
            <button className="button" type="submit" disabled={!file || importing}>
              <BusyLabel busy={importing} working="Importing…" idle="Import" />
            </button>
          </p>
        </form>
      </section>
    </>
  );
}
