import { useState } from 'react';
import { useNavigate, useSearchParams } from 'react-router';
import { PageHeader } from '@/components/PageHeader';
import { identifyAddon } from '@/playback/addons/addonClient';
import { isValidAddonUrl, useAddonStore } from '@/playback/addons/addonStore';
import { settingsUi } from './settingsStyles';

/**
 * Web landing page for shared `https://yashaswahuh.is-a.dev/Violence/addon?v=1&u=...` links.
 * Validates the target URL and asks the user explicitly before adding it.
 */
export default function AddonLandingPage() {
  const [params] = useSearchParams();
  const navigate = useNavigate();
  const rawUrl = params.get('u')?.trim() ?? '';
  const nameHint = params.get('n')?.trim() ?? '';
  const [busy, setBusy] = useState(false);
  const [status, setStatus] = useState<string | null>(null);
  const valid = isValidAddonUrl(rawUrl);

  async function addNow() {
    if (!valid || busy) return;
    setBusy(true);
    setStatus(null);
    try {
      const { baseUrl, manifest } = await identifyAddon(rawUrl);
      const saved = useAddonStore.getState().addAddon({
        baseUrl,
        label: nameHint || manifest.name,
        manifest,
      });
      setStatus(`Added ${saved.label}`);
      setTimeout(() => navigate('/settings'), 700);
    } catch (err) {
      setStatus(err instanceof Error ? err.message : 'Could not reach addon');
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className={settingsUi.centered}>
      <PageHeader title="Violence Custom Addon" />
      <div className={settingsUi.body}>
        <section className={settingsUi.group}>
          <div className={`${settingsUi.row} flex-col !items-start gap-2`}>
            <h2 className="type-title-3">{nameHint || 'Add Violence Addon'}</h2>
            <p className="type-callout text-secondary break-all">
              {valid ? rawUrl : 'This Violence addon link is missing a valid https:// address.'}
            </p>
            {status && <p className="type-callout text-key">{status}</p>}
            {valid && (
              <div className="mt-2 flex flex-wrap gap-2">
                <button
                  type="button"
                  disabled={busy}
                  onClick={() => void addNow()}
                  className="rounded-lg bg-key px-4 py-2 type-callout font-semibold text-black disabled:opacity-50"
                >
                  {busy ? 'Testing…' : 'Test & Add to Web Player'}
                </button>
                <a
                  href={`violence://addon?v=1&u=${encodeURIComponent(rawUrl)}${nameHint ? `&n=${encodeURIComponent(nameHint)}` : ''}`}
                  className="rounded-lg bg-quaternary px-4 py-2 type-callout font-semibold text-primary"
                >
                  Open in Violence App
                </a>
              </div>
            )}
          </div>
        </section>
      </div>
    </div>
  );
}
