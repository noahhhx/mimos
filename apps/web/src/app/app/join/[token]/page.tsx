"use client";

import Link from "next/link";
import { useParams, useRouter } from "next/navigation";
import { useEffect, useState } from "react";

import { joinHousehold, previewHouseholdInvite, type HouseholdInvitePreview } from "@mimos/api-client";

import { BusyLabel } from "@/components/busy-label";
import { useAuth } from "@/components/auth-provider";
import { PageHeader } from "@/components/page-header";
import { SignInPrompt } from "@/components/sign-in-prompt";
import { apiClient } from "@/lib/api";
import { appBaseUrl } from "@/lib/config";
import { appJoinLink, householdName, listNames } from "@/lib/household";

type Preview =
  | { state: "loading" }
  | { state: "invalid"; message: string }
  | { state: "ok"; data: HouseholdInvitePreview };

const INVALID = "Invalid invite link. Ask for a new one.";

/**
 * Joining a household from an invite link (ADR-0019): who is in it, then
 * exactly what joining does to what the visitor has now, then a confirm.
 * A visitor who is not signed in signs in (or registers) and comes back
 * here.
 */
export default function JoinPage() {
  const { user } = useAuth();
  const params = useParams<{ token: string }>();
  const router = useRouter();
  const [preview, setPreview] = useState<Preview>({ state: "loading" });
  const [joining, setJoining] = useState(false);
  const [joinError, setJoinError] = useState<string | null>(null);

  const token = params.token ? decodeURIComponent(params.token) : "";
  const subject = user?.profile.sub ?? null;
  useEffect(() => {
    if (!subject || !token) {
      return;
    }
    let cancelled = false;
    void previewHouseholdInvite({ client: apiClient, body: { token } }).then((result) => {
      if (cancelled) {
        return;
      }
      if (result.data) {
        setPreview({ state: "ok", data: result.data });
        return;
      }
      const problem = result.error as { detail?: string } | undefined;
      const status = result.response?.status;
      setPreview({ state: "invalid", message: status === 410 && problem?.detail ? problem.detail : INVALID });
    });
    return () => {
      cancelled = true;
    };
  }, [subject, token]);

  if (!user) {
    return (
      <>
        <PageHeader eyebrow="Household" title="You have an invite" />
        <SignInPrompt returnTo={`/app/join/${encodeURIComponent(token)}`}>
          Someone invited you to share their household. Sign in or create an account to see it.
        </SignInPrompt>
        <OpenInApp token={token} />
      </>
    );
  }

  if (preview.state === "loading") {
    return (
      <>
        <PageHeader eyebrow="Household" title="Invite" />
        <p className="muted">Loading…</p>
      </>
    );
  }

  if (preview.state === "invalid") {
    return (
      <>
        <PageHeader eyebrow="Household" title="This invite cannot be used" />
        <p className="card error" role="alert">
          {preview.message}
        </p>
        <p>
          <Link href="/app">Go to Kitchen</Link>
        </p>
      </>
    );
  }

  const { members, alreadyMember, currentHouseholdShared, expiresAt } = preview.data;
  const names = members.map((member) => member.displayName);

  if (alreadyMember) {
    return (
      <>
        <PageHeader eyebrow="Household" title="You are already in this household" />
        <p>
          <Link href="/app/household">See your household</Link>
        </p>
      </>
    );
  }

  const join = async () => {
    setJoining(true);
    setJoinError(null);
    const result = await joinHousehold({ client: apiClient, body: { token } });
    if (!result.data) {
      setJoining(false);
      const problem = result.error as { detail?: string } | undefined;
      setJoinError(problem?.detail ?? "Could not join the household.");
      return;
    }
    router.push("/app/household");
  };

  return (
    <>
      <PageHeader eyebrow="Household" title={`Join ${householdName(names)}?`} />

      <section className="card" aria-labelledby="what-heading">
        <h2 id="what-heading">If you join</h2>
        <p>You will share recipes, ingredients, plans, shopping lists, and plugins with {listNames(names)}.</p>
        {currentHouseholdShared ? (
          <ul className="consequences">
            <li>
              You leave your current household. Its recipes, ingredients, plans, and shopping lists stay with it,
              including yours.
            </li>
            <li>You stop eating its planned meals, and logged meals no longer link to its recipes.</li>
            <li>Your log, fuel settings, and training stay private.</li>
          </ul>
        ) : (
          <ul className="consequences">
            <li>Your recipes and own ingredients come with you. Everyone in the household can change them.</li>
            <li>Your plans, shopping lists, and plugin settings are deleted. You use the household&apos;s.</li>
            <li>Your log, fuel settings, and training stay private.</li>
          </ul>
        )}
        <p className="muted">
          Expires {new Date(expiresAt).toLocaleString(undefined, { dateStyle: "medium", timeStyle: "short" })}.
        </p>
      </section>

      {joinError && (
        <p className="card error" role="alert">
          {joinError}
        </p>
      )}
      <div className="button-row">
        <button type="button" className="button" onClick={() => void join()} disabled={joining}>
          <BusyLabel busy={joining} working="Joining…" idle="Join household" />
        </button>
        <Link className="button secondary" href="/app">
          Not now
        </Link>
      </div>
      <OpenInApp token={token} />
    </>
  );
}

/** The same invite in the Android app, which cannot claim this site's links (ADR-0029). */
function OpenInApp({ token }: { token: string }) {
  return (
    <p className="muted">
      Using the Android app? <a href={appJoinLink(appBaseUrl, token)}>Open in the app</a>
    </p>
  );
}
