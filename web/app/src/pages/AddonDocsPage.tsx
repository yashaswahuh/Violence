import { Link } from 'react-router';
import { PageHeader } from '@/components/PageHeader';
import { settingsUi } from './settingsStyles';

/**
 * Violence Addon Protocol & App-Lock Auth v1 documentation (/docs).
 */
export default function AddonDocsPage() {
  return (
    <div className={settingsUi.centered}>
      <PageHeader title="Violence Addon Docs" />
      <div className={settingsUi.body}>
        <section className={settingsUi.group}>
          <div className={`${settingsUi.row} flex-col !items-start gap-2`}>
            <h2 className="type-title-3">Overview</h2>
            <p className="type-callout text-secondary">
              Violence addons are plain HTTP/JSON servers. Paste a single addon URL (or open a{' '}
              <code>violence://addon?v=1&amp;u=...</code> link) under{' '}
              <Link to="/settings" className="text-key underline">
                Settings → Sources &amp; Addons
              </Link>{' '}
              on Phone, TV, Desktop, or Web.
            </p>
          </div>
        </section>

        <h2 className={settingsUi.sectionHeader}>Endpoints</h2>
        <section className={settingsUi.group}>
          <div className={`${settingsUi.row} flex-col !items-start gap-1.5`}>
            <code className="type-callout text-primary">GET /</code>
            <p className="type-caption text-secondary">
              Human-friendly Setup &amp; Customizer page (public). Stateless user overrides use{' '}
              <code>/c/&lt;base64url-token&gt;/manifest.json</code>.
            </p>
          </div>
          <div className={`${settingsUi.row} flex-col !items-start gap-1.5`}>
            <code className="type-callout text-primary">GET /health</code>
            <p className="type-caption text-secondary">
              Public liveness check returning <code>{`{ ok, name, version, lockedTo: "Violence", authMode }`}</code>.
            </p>
          </div>
          <div className={`${settingsUi.row} flex-col !items-start gap-1.5`}>
            <code className="type-callout text-primary">GET /manifest.json</code>
            <p className="type-caption text-secondary">
              Returns addon <code>id</code>, <code>name</code>, <code>version</code>, <code>resources</code>{' '}
              (<code>search</code>, <code>stream</code>, optional <code>lyrics</code>, <code>canvas</code>,{' '}
              <code>autoeq</code>), and dynamic <code>settings</code>.
            </p>
          </div>
          <div className={`${settingsUi.row} flex-col !items-start gap-1.5`}>
            <code className="type-callout text-primary">GET /search?q=&lt;query&gt;&amp;quality=&lt;tier&gt;</code>
            <p className="type-caption text-secondary">
              Returns <code>{`{ tracks: [...] }`}</code>. Supported tiers: <code>HI_RES</code>,{' '}
              <code>LOSSLESS</code>, <code>HIGH</code>, <code>MEDIUM</code>, <code>LOW</code>.
            </p>
          </div>
          <div className={`${settingsUi.row} flex-col !items-start gap-1.5`}>
            <code className="type-callout text-primary">GET /stream/&lt;trackId&gt;?quality=&lt;tier&gt;</code>
            <p className="type-caption text-secondary">
              Returns direct stream metadata (<code>url</code>, <code>format</code>, <code>codec</code>,{' '}
              <code>bitDepth</code>, <code>sampleRate</code>, <code>bitrate</code>, <code>manifest</code>).
            </p>
          </div>
        </section>

        <h2 className={settingsUi.sectionHeader}>Violence Client Lock (Auth v1)</h2>
        <section className={settingsUi.group}>
          <div className={`${settingsUi.row} flex-col !items-start gap-2`}>
            <p className="type-callout text-secondary">
              Violence addons can enforce client locking so only verified Violence apps can query{' '}
              <code>/manifest.json</code>, <code>/search</code>, <code>/stream/*</code>, and extras. Every
              Violence client signs requests automatically with two headers:
            </p>
            <ul className="list-disc pl-5 type-caption text-secondary space-y-1">
              <li>
                <code>X-Violence-Client</code>: <code>violence/&lt;android|tv|desktop|web&gt;/&lt;version&gt;</code>
              </li>
              <li>
                <code>X-Violence-App-Proof</code>: <code>&lt;unixSec&gt;.&lt;nonce&gt;.&lt;hmacSha256Hex&gt;</code>
              </li>
            </ul>
            <p className="type-caption text-secondary">
              HMAC payload:{' '}
              <code>{`METHOD\\nPATH_AND_QUERY\\nHOST\\nTIMESTAMP\\nNONCE`}</code> (±300s clock skew).
            </p>
            <p className="type-caption text-secondary">
              Enforcement modes (<code>VIOLENCE_AUTH_MODE</code>): <strong>enforce</strong> (default — missing
              proof returns <code>401 Unauthorized</code>, invalid client or signature returns{' '}
              <code>403 Forbidden</code>), <strong>log</strong>, or <strong>off</strong>.
            </p>
          </div>
        </section>
      </div>
    </div>
  );
}
