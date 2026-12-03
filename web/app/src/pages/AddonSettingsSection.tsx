import { ArrowDown, ArrowUp, Share2, Trash2 } from 'lucide-react';
import { useEffect, useState } from 'react';
import { Link } from 'react-router';
import {
  AddonPermissionNeededError,
  fetchAddonAutoEq,
  identifyAddon,
  requestAddonPermission,
} from '@/playback/addons/addonClient';
import { useAddonStore } from '@/playback/addons/addonStore';
import type { AddonAutoEqProfile, AddonConfig } from '@/playback/addons/types';
import { parseParametricEq, useWebAutoEq } from '@/playback/autoeq/webAutoEq';
import { searchBuiltInAutoEq, type BuiltInAutoEqProfile } from '@/playback/autoeq/webAutoEqDb';
import { Toggle } from './IntegrationSettings';
import { settingsUi } from './settingsStyles';

export function AddonSettingsSection() {
  const addons = useAddonStore((s) => s.addons);
  const { addAddon, removeAddon, toggleAddon, moveAddon, updateSettings } = useAddonStore.getState();

  const [urlInput, setUrlInput] = useState('');
  const [busy, setBusy] = useState(false);
  const [status, setStatus] = useState<string | null>(null);
  const [needsPermOrigin, setNeedsPermOrigin] = useState<string | null>(null);
  const [expandedId, setExpandedId] = useState<string | null>(null);

  const autoEq = useWebAutoEq();
  const [builtInEqResults, setBuiltInEqResults] = useState<BuiltInAutoEqProfile[]>([]);
  const [eqResults, setEqResults] = useState<AddonAutoEqProfile[]>([]);
  const [eqQuery, setEqQuery] = useState('');
  const [eqBusy, setEqBusy] = useState(false);

  useEffect(() => {
    const trimmed = eqQuery.trim();
    if (!trimmed) {
      setBuiltInEqResults([]);
      return;
    }
    let cancelled = false;
    const timer = setTimeout(() => {
      void searchBuiltInAutoEq(trimmed, 25)
        .then((rows) => {
          if (!cancelled) setBuiltInEqResults(rows);
        })
        .catch(() => {
          if (!cancelled) setBuiltInEqResults([]);
        });
    }, 120);
    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
  }, [eqQuery]);

  async function handleAdd() {
    if (!urlInput.trim() || busy) return;
    setBusy(true);
    setStatus(null);
    setNeedsPermOrigin(null);
    try {
      const { baseUrl, manifest } = await identifyAddon(urlInput);
      const saved = addAddon({ baseUrl, label: manifest.name, manifest });
      setUrlInput('');
      setStatus(`Added ${saved.label}`);
    } catch (err) {
      if (err instanceof AddonPermissionNeededError) {
        setNeedsPermOrigin(err.origin);
        setStatus(err.message);
      } else {
        setStatus(err instanceof Error ? err.message : 'Could not add addon');
      }
    } finally {
      setBusy(false);
    }
  }

  async function loadAddonEq() {
    setEqBusy(true);
    try {
      const enabled = addons.filter((a) => a.enabled);
      const lists = await Promise.all(enabled.map((a) => fetchAddonAutoEq(a, eqQuery)));
      setEqResults(lists.flatMap((r) => r?.profiles ?? []));
    } finally {
      setEqBusy(false);
    }
  }

  function handleEqFile(file: File | undefined) {
    if (!file) return;
    void file.text().then((txt) => {
      const parsed = parseParametricEq(txt, file.name.replace(/\.txt$/i, ''), 'Local File');
      if (parsed.bands.length) autoEq.setProfile(parsed, true);
    });
  }

  function copyShareLink(addon: AddonConfig) {
    const shareUrl = `${window.location.origin}${import.meta.env.BASE_URL ?? '/'}addon?v=1&u=${encodeURIComponent(addon.baseUrl)}&n=${encodeURIComponent(addon.label)}`;
    void navigator.clipboard?.writeText(shareUrl);
    setStatus(`Copied share link for ${addon.label}`);
  }

  return (
    <>
      <h2 className={settingsUi.sectionHeader}>Sources &amp; Addons</h2>
      <section className={settingsUi.group}>
        <div className={`${settingsUi.row} flex-col !items-stretch gap-2`}>
          <div className="flex flex-wrap items-center gap-2">
            <input
              type="url"
              value={urlInput}
              onChange={(e) => {
                setUrlInput(e.target.value);
                setStatus(null);
                setNeedsPermOrigin(null);
              }}
              onKeyDown={(e) => e.key === 'Enter' && void handleAdd()}
              placeholder="Paste addon link (https://…/manifest.json)"
              className="min-w-0 flex-1 rounded-[8px] border-0 bg-quaternary px-3 py-1.5 type-body text-primary placeholder:text-tertiary"
            />
            <button
              type="button"
              disabled={!urlInput.trim() || busy}
              onClick={() => void handleAdd()}
              className={settingsUi.inlineButton}
            >
              {busy ? 'Testing…' : 'Add'}
            </button>
          </div>
          {status && (
            <div className="flex flex-wrap items-center gap-2">
              <span className="type-callout text-secondary">{status}</span>
              {needsPermOrigin && (
                <button
                  type="button"
                  className={settingsUi.inlineButton}
                  onClick={() => void requestAddonPermission(needsPermOrigin)}
                >
                  Grant Access
                </button>
              )}
            </div>
          )}
        </div>

        {addons.map((addon, idx) => {
          const settingsList = (addon.manifest?.settings ?? []).filter((s) => s.key);
          const expanded = expandedId === addon.id;
          return (
            <div key={addon.id} className="hairline-[16px]">
              <div className={settingsUi.row}>
                <div className={settingsUi.rowText}>
                  <span className="flex items-center gap-2">
                    <span className="type-callout text-secondary">{idx + 1}.</span>
                    <span>{addon.label}</span>
                  </span>
                  <span className={settingsUi.rowDetail}>
                    {(addon.manifest?.resources ?? ['search', 'stream']).join(' · ')}
                  </span>
                </div>
                <div className="flex items-center gap-1.5">
                  {settingsList.length > 0 && (
                    <button
                      type="button"
                      className={settingsUi.inlineButton}
                      onClick={() => setExpandedId(expanded ? null : addon.id)}
                    >
                      {expanded ? 'Hide' : 'Settings'}
                    </button>
                  )}
                  <button
                    type="button"
                    aria-label="Move up"
                    disabled={idx === 0}
                    onClick={() => moveAddon(addon.id, -1)}
                    className="p-1 text-secondary disabled:opacity-30"
                  >
                    <ArrowUp size={15} />
                  </button>
                  <button
                    type="button"
                    aria-label="Move down"
                    disabled={idx === addons.length - 1}
                    onClick={() => moveAddon(addon.id, 1)}
                    className="p-1 text-secondary disabled:opacity-30"
                  >
                    <ArrowDown size={15} />
                  </button>
                  <button
                    type="button"
                    aria-label="Share addon"
                    onClick={() => copyShareLink(addon)}
                    className="p-1 text-secondary hover:text-primary"
                  >
                    <Share2 size={15} />
                  </button>
                  <button
                    type="button"
                    aria-label="Remove addon"
                    onClick={() => removeAddon(addon.id)}
                    className="p-1 text-secondary hover:text-red-400"
                  >
                    <Trash2 size={15} />
                  </button>
                  <input
                    type="checkbox"
                    className={settingsUi.switch}
                    checked={addon.enabled}
                    onChange={(e) => toggleAddon(addon.id, e.target.checked)}
                  />
                </div>
              </div>

              {expanded && settingsList.length > 0 && (
                <div className="flex flex-col gap-2 bg-quaternary/40 px-4 py-3">
                  {settingsList.map((s) => {
                    const current = addon.userSettings[s.key] ?? (s.default !== undefined ? String(s.default) : '');
                    const opts = s.options ?? [];
                    const isToggle = s.type === 'toggle' || (opts.length === 0 && (current === 'true' || current === 'false'));
                    return (
                      <div key={s.key} className="flex items-center justify-between gap-3">
                        <span className="type-callout text-primary">{s.label || s.key}</span>
                        {isToggle ? (
                          <input
                            type="checkbox"
                            className={settingsUi.switch}
                            checked={current === 'true' || current === '1'}
                            onChange={(e) =>
                              updateSettings(addon.id, { ...addon.userSettings, [s.key]: e.target.checked ? 'true' : 'false' })
                            }
                          />
                        ) : opts.length > 0 ? (
                          <select
                            value={current}
                            onChange={(e) =>
                              updateSettings(addon.id, { ...addon.userSettings, [s.key]: e.target.value })
                            }
                            className="rounded-[8px] border-0 bg-quaternary px-2.5 py-1 type-callout text-primary"
                          >
                            {opts.map((o) => {
                              const v = o.value !== undefined ? String(o.value) : '';
                              return (
                                <option key={v} value={v}>
                                  {o.label || v}
                                </option>
                              );
                            })}
                          </select>
                        ) : (
                          <input
                            type="text"
                            value={current}
                            onChange={(e) =>
                              updateSettings(addon.id, { ...addon.userSettings, [s.key]: e.target.value })
                            }
                            className="w-44 rounded-[8px] border-0 bg-quaternary px-2.5 py-1 type-callout text-primary"
                          />
                        )}
                      </div>
                    );
                  })}
                </div>
              )}
            </div>
          );
        })}
      </section>
      <p className={settingsUi.footer}>
        Violence addons are tried in order above YouTube Music for FLAC and high-bitrate streams.{' '}
        <Link to="/docs" className="text-key underline">
          Addon Docs
        </Link>
      </p>

      <h2 className={settingsUi.sectionHeader}>Headphone AutoEQ</h2>
      <section className={settingsUi.group}>
        <Toggle
          label="AutoEQ Calibration"
          detail={autoEq.profile ? `${autoEq.profile.model} (${autoEq.profile.bands.length} bands)` : 'Search 8,850+ headphones below or import a .txt'}
          checked={autoEq.enabled}
          onChange={autoEq.setEnabled}
        />
        <div className={`${settingsUi.row} flex-wrap gap-2`}>
          <label className={`${settingsUi.inlineButton} cursor-pointer`}>
            Import .txt
            <input
              type="file"
              accept=".txt"
              className="hidden"
              onChange={(e) => handleEqFile(e.target.files?.[0])}
            />
          </label>
          <input
            type="text"
            value={eqQuery}
            onChange={(e) => setEqQuery(e.target.value)}
            placeholder="Search headphone or IEM (e.g. Tangzu, Sony)"
            className="min-w-0 flex-1 rounded-[8px] border-0 bg-quaternary px-2.5 py-1 type-callout text-primary placeholder:text-tertiary"
          />
          {addons.some((a) => a.enabled) && (
            <button
              type="button"
              disabled={eqBusy}
              onClick={() => void loadAddonEq()}
              className={settingsUi.inlineButton}
            >
              {eqBusy ? 'Loading…' : 'From Addons'}
            </button>
          )}
        </div>
        {builtInEqResults.map((p) => (
          <button
            key={`db_${p.model}_${p.source}_${p.category}`}
            type="button"
            className={`${settingsUi.integrationPlain} ${settingsUi.linkRow}`}
            onClick={() => autoEq.setProfile(p, true)}
          >
            <span className={settingsUi.integrationName}>{p.model}</span>
            <span className={settingsUi.value}>{[p.source, p.category].filter(Boolean).join(' · ')}</span>
          </button>
        ))}
        {eqResults.map((p) => (
          <button
            key={`${p.model}_${p.source ?? ''}`}
            type="button"
            className={`${settingsUi.integrationPlain} ${settingsUi.linkRow}`}
            onClick={() => autoEq.setProfile(parseParametricEq(p.parametricText, p.model, p.source ?? 'Addon'), true)}
          >
            <span className={settingsUi.integrationName}>{p.model}</span>
            <span className={settingsUi.value}>{p.source || 'Addon'}</span>
          </button>
        ))}
      </section>
    </>
  );
}
