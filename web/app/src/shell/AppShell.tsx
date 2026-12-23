import { Loader2, Sparkles, X } from 'lucide-react';
import { lazy, Suspense, useEffect, useState } from 'react';
import { resumeSession, useParty } from '@/party/listenTogether';
import { startPartySync } from '@/party/partySync';
import { stopBestPartPreview, useBestPartPreview } from '@/playback/bestPartPreview';
import { useDiscordPresence } from '@/playback/discordPresence';
import { startHistoryReporting } from '@/playback/historyReporting';
import { startLivePresence } from '@/playback/livePresence';
import { startLocalPlayTracking } from '@/playback/smartPlaylists';
import { Outlet } from 'react-router';
import { PrefetchLink } from '@/components/PrefetchLink';
import { config } from '@/config';
import { useExtension } from '@/extension/useExtension';
import { isMobileBrowser } from '@/lib/platform';
import { useProfile } from '@/profile/store';
import { partyPlayer } from '@/state/player';
import { useUi } from '@/state/ui';
import { useKeyboardShortcuts } from './useKeyboardShortcuts';
import { Banner, bannerButtonClass } from './Banner';
import { MobileTopBar } from './MobileTopBar';
import { PlayerBar } from './PlayerBar';
import { SidePanel } from './SidePanel';
import { Sidebar } from './Sidebar';
import { ViolenceBackground } from '@/components/style/ViolenceBackground';

const mobile = isMobileBrowser();

// It carries am-lyrics; loaded the first time it opens, as the side panel's lyrics are.
const FullScreenPlayer = lazy(() => import('./FullScreenPlayer').then((m) => ({ default: m.FullScreenPlayer })));

function BestPartPreviewBanner() {
  const preview = useBestPartPreview((s) => s.preview);
  if (!preview) return null;
  return (
    <div
      className="glass-pill fixed right-5 bottom-[calc(var(--player-pill-height)+var(--player-bottom-offset)+14px)] z-[calc(var(--z-web-chrome)+1)] flex w-[min(320px,calc(100vw-40px))] items-center gap-3 rounded-[14px] px-3.5 py-2.5 shadow-glass"
      role="status"
      aria-live="polite"
    >
      <div className="grid size-8 flex-none place-items-center rounded-full bg-key/20 text-key">
        {preview.loading ? <Loader2 size={16} className="animate-spin" /> : <Sparkles size={16} />}
      </div>
      <div className="min-w-0 flex-1">
        <p className="truncate type-callout-emphasized text-primary">{preview.title || '15s Preview'}</p>
        <p className="truncate type-footnote text-secondary">
          {preview.error
            ? preview.error
            : preview.loading
              ? 'Loading 15s Best Part preview…'
              : `15s Preview · ${preview.artist || 'Best Part'}`}
        </p>
        {!preview.error && (
          <div className="mt-1.5 h-1 overflow-hidden rounded-full bg-quaternary">
            <div className="h-full rounded-full bg-key transition-[width] duration-100" style={{ width: `${preview.progress * 100}%` }} />
          </div>
        )}
      </div>
      <button
        type="button"
        className="grid size-7 flex-none place-items-center rounded-full text-secondary hover:bg-quinary hover:text-primary"
        aria-label="Stop 15s preview"
        onClick={stopBestPartPreview}
      >
        <X size={15} />
      </button>
    </div>
  );
}

/**
 * The app frame (report §1): glass sidebar, the scrolling page, the floating
 * player pill, the side panel, and the bottom band when there is one.
 */
export function AppShell() {
  useKeyboardShortcuts();
  useDiscordPresence();
  // Listen Together: pick a party back up after a reload, and keep the player in step with it.
  useEffect(() => {
    resumeSession();
    return startPartySync();
  }, []);
  // Plays into the account's YouTube Music history (Settings › Share Listening Activity).
  useEffect(() => startHistoryReporting(), []);
  // Local play history for On-Device Smart Playlists (On Repeat, Forgotten Favorites, Deep Cuts).
  useEffect(() => startLocalPlayTracking(), []);
  // Counts this tab in the "listening now" figure beside the phone and PC apps.
  useEffect(() => startLivePresence(), []);
  const extension = useExtension();
  const bannerDismissed = useUi((s) => s.installBannerDismissed);
  const dismissBanner = useUi((s) => s.dismissInstallBanner);
  const fullScreen = useUi((s) => s.fullScreen);
  // The one-time, skippable offer to make a profile; shown only when nothing more important is.
  const hasProfile = useProfile((s) => s.profile !== null);
  const [suggestProfile, setSuggestProfile] = useState(() => useProfile.getState().shouldSuggest());
  const handleSuggestion = () => {
    useProfile.getState().markSuggestionHandled();
    setSuggestProfile(false);
  };

  // Listen Together notices that matter wherever the listener is in the app.
  const partyAudioBlocked = useParty((s) => !!s.code && s.audioBlocked);
  const partyStalled = useParty((s) => (s.code ? s.stalledTrack : null));

  let banner = null;
  if (partyAudioBlocked) {
    banner = (
      <Banner
        title="Tap to start the party’s audio."
        detail="Your browser holds back sound until you interact with the page."
        action={
          <button className={bannerButtonClass} onClick={() => partyPlayer.play()}>
            Start audio
          </button>
        }
      />
    );
  } else if (partyStalled) {
    banner = (
      <Banner
        title="Can’t play this song here."
        detail={`“${partyStalled}” won’t play in this browser. You’ll rejoin the party on the next song.`}
        action={
          <PrefetchLink className={bannerButtonClass} to="/settings/listen-together">
            Open party
          </PrefetchLink>
        }
      />
    );
  } else if (mobile) {
    banner = (
      <Banner
        title="Violence is better in the app."
        detail="Phone browsers can’t run the Violence extension. The Android app has everything."
        action={
          config.androidAppUrl ? (
            <a className={bannerButtonClass} href={config.androidAppUrl} target="_blank" rel="noreferrer">
              Get the App
            </a>
          ) : undefined
        }
      />
    );
  } else if (extension.state === 'missing' && !bannerDismissed) {
    banner = (
      <Banner
        title="Play YouTube Music with the Violence extension."
        detail="Playback, YouTube Music sign-in, Spotify and Discord need the extension. Addons and lyrics work without it."
        action={
          <PrefetchLink className={bannerButtonClass} to="/extension">
            Get the Extension
          </PrefetchLink>
        }
        onDismiss={dismissBanner}
      />
    );
  } else if (suggestProfile && !hasProfile) {
    banner = (
      <Banner
        title="Make your Violence profile."
        detail="Pick a name and a picture so friends see you in Listen Together. Optional: everything works without it."
        action={
          <PrefetchLink className={bannerButtonClass} to="/settings/profile" onClick={handleSuggestion}>
            Create Profile
          </PrefetchLink>
        }
        onDismiss={handleSuggestion}
      />
    );
  }

  return (
    <div className="grid h-full grid-rows-[minmax(0,1fr)_auto]">
      <ViolenceBackground />
      {/* The side panel slides in from beyond the right edge; never let it scroll the page. */}
      <div className="relative min-h-0 overflow-hidden">
        <Sidebar />
        <MobileTopBar />
        {/* The page scrolls under the fixed sidebar and the floating player. */}
        <main
          id="scrollable-page"
          className="absolute inset-0 overflow-x-hidden overflow-y-auto pl-(--web-navigation-width) [scrollbar-gutter:stable] data-tint:bg-(--page-tint) data-tint:transition-[background-color] data-tint:duration-300 data-tint:ease-in max-sm:pt-(--mobile-top-bar-height) max-sm:pl-0"
        >
          {/* Clears the floating pill: its height, its offset, and some air. */}
          <div className="min-h-full pb-[calc(var(--player-pill-height)+var(--player-bottom-offset)+40px)]">
            <Outlet />
          </div>
        </main>
        <PlayerBar />
        <BestPartPreviewBanner />
        <SidePanel />
      </div>
      {banner}
      {fullScreen && (
        <Suspense fallback={null}>
          <FullScreenPlayer />
        </Suspense>
      )}
    </div>
  );
}
