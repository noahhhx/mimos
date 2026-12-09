import Link from "next/link";

import { CreateAccountButton } from "@/components/create-account-button";
import { SplitPage } from "@/components/split-page";

/** The user guide, published from main to GitHub Pages (mkdocs.yml). */
const DOCS_URL = "https://noahhhx.github.io/mimos/";

/**
 * The public landing page, statically generated at build time
 * (SEO-friendly by construction). Create account is its only client
 * component.
 */
export default function HomePage() {
  return (
    <SplitPage
      rail={
        <>
          <header className="page-header">
            <p className="eyebrow">A recipe companion for people who cook</p>
            <h1>Mimos</h1>
          </header>
          <p className="lede">
            Free recipes, a place for your own, and plans, shopping lists, and a log of what you eat.
          </p>
        </>
      }
    >
      <p className="cta">
        <CreateAccountButton primary />
        <Link href="/app" className="button">
          Open the app
        </Link>
        <Link href="/recipes" className="button secondary">
          Browse the library
        </Link>
        <a href={DOCS_URL} className="button secondary">
          Read the guide
        </a>
      </p>

      <div className="card">
        <h2>On Android</h2>
        <p>
          Mimos for Android needs no app store or Google services. Connect it to this server and sign in.{" "}
          <a href={`${DOCS_URL}guide/android-app/`}>Get the app</a>.
        </p>
      </div>

      <div className="card">
        <h2>Self-hosting</h2>
        <p>Run it on our cloud or your own hardware. Start the stack with Docker:</p>
        <pre>
          <code>
            git clone https://github.com/noahhhx/mimos.git{"\n"}cd mimos/deploy/docker{"\n"}docker compose up -d --wait
          </code>
        </pre>
        <p>
          On a server? See the <a href={`${DOCS_URL}self-hosting/`}>self-hosting guide</a>.
        </p>
      </div>
    </SplitPage>
  );
}
