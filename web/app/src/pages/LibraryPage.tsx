import { Disc3, Flame, History, Play, Shuffle } from 'lucide-react';
import { useEffect, useRef } from 'react';
import { Link, Navigate, useParams } from 'react-router';
import { PageHeader } from '@/components/PageHeader';
import { CircleLockup, SquareLockup, VideoLockup } from '@/components/music/Lockups';
import { EmptyState, LoadError, LoadMoreError, NeedsExtension } from '@/components/music/States';
import { TrackList } from '@/components/music/TrackList';
import { isLibrarySection, LIBRARY_SECTIONS } from '@/data/music/library';
import { useLibrary, useSignedIn, useYouTubeReady } from '@/data/music/queries';
import { useYtAuth } from '@/extension/useYtAuth';
import { sizedArtwork } from '@/lib/artwork';
import {
  isSmartPlaylistId,
  SMART_DEEP_CUTS,
  SMART_FORGOTTEN,
  SMART_ON_REPEAT,
  useSmartPlaylists,
  type SmartPlaylist,
  type SmartPlaylistId,
} from '@/playback/smartPlaylists';
import { PlainSkeleton } from '@/skeletons/PageSkeletons';
import { usePlayer } from '@/state/player';
import { seeAllGrid, seeAllTracks } from './pageStyles';

const SMART_META: Record<SmartPlaylistId, { gradient: string; Icon: typeof Flame }> = {
  [SMART_ON_REPEAT]: { gradient: 'from-[#3F7BFF] to-[#7C3AED]', Icon: Flame },
  [SMART_FORGOTTEN]: { gradient: 'from-[#EC4899] to-[#F59E0B]', Icon: History },
  [SMART_DEEP_CUTS]: { gradient: 'from-[#10B981] to-[#0EA5E9]', Icon: Disc3 },
};

function SmartPlaylistsSection({ playlists }: { playlists: SmartPlaylist[] }) {
  const playTracks = usePlayer((s) => s.playTracks);
  return (
    <section className="mx-(--body-gutter) mb-8">
      <div className="mb-3 flex items-baseline justify-between">
        <h2 className="type-title-2-emphasized text-primary">Smart Playlists</h2>
        <span className="type-callout text-secondary">Generated on-device from your play history</span>
      </div>
      <div className="grid grid-cols-[repeat(auto-fill,minmax(220px,1fr))] gap-4">
        {playlists.map((pl) => {
          const { gradient, Icon } = SMART_META[pl.id];
          const cover = pl.tracks.find((t) => t.thumbnail)?.thumbnail;
          return (
            <Link
              key={pl.id}
              to={`/library/${pl.id}`}
              className="group relative flex items-center gap-3 overflow-hidden rounded-[12px] bg-quinary p-3 transition-colors hover:bg-quaternary"
            >
              <div
                className={`relative grid size-14 flex-none place-items-center overflow-hidden rounded-[8px] bg-gradient-to-br ${gradient} text-white`}
              >
                {cover ? (
                  <img
                    src={sizedArtwork(cover, 120)}
                    alt=""
                    className="size-full object-cover"
                    referrerPolicy="no-referrer"
                  />
                ) : (
                  <Icon size={22} />
                )}
              </div>
              <div className="min-w-0 flex-1">
                <p className="truncate type-body-emphasized text-primary">{pl.title}</p>
                <p className="truncate type-callout text-secondary">{pl.subtitle}</p>
                <p className="mt-0.5 type-footnote text-tertiary">
                  {pl.tracks.length} {pl.tracks.length === 1 ? 'song' : 'songs'}
                </p>
              </div>
              {pl.tracks.length > 0 && (
                <button
                  type="button"
                  aria-label={`Play ${pl.title}`}
                  className="grid size-8 flex-none place-items-center rounded-full bg-key-bg text-white opacity-90 transition-transform hover:scale-105 hover:opacity-100"
                  onClick={(e) => {
                    e.preventDefault();
                    e.stopPropagation();
                    playTracks(pl.tracks, 0, { title: pl.title, type: 'playlist', id: pl.id });
                  }}
                >
                  <Play size={14} fill="currentColor" />
                </button>
              )}
            </Link>
          );
        })}
      </div>
    </section>
  );
}

function SmartPlaylistDetail({ playlist }: { playlist: SmartPlaylist }) {
  const playTracks = usePlayer((s) => s.playTracks);
  const toggleShuffle = usePlayer((s) => s.toggleShuffle);
  const shuffle = usePlayer((s) => s.shuffle);
  return (
    <>
      <PageHeader title={playlist.title} />
      <div className="mx-(--body-gutter) mb-5 flex flex-wrap items-center justify-between gap-3">
        <p className="type-body text-secondary">
          {playlist.subtitle} · {playlist.tracks.length} {playlist.tracks.length === 1 ? 'song' : 'songs'}
        </p>
        {playlist.tracks.length > 0 && (
          <div className="flex items-center gap-2">
            <button
              type="button"
              className="inline-flex items-center gap-1.5 rounded-pill bg-key-bg px-4 py-1.5 type-body-emphasized text-white"
              onClick={() => playTracks(playlist.tracks, 0, { title: playlist.title, type: 'playlist', id: playlist.id })}
            >
              <Play size={14} fill="currentColor" />
              Play
            </button>
            <button
              type="button"
              className="inline-flex items-center gap-1.5 rounded-pill bg-quinary px-4 py-1.5 type-body-emphasized text-primary hover:bg-quaternary"
              onClick={() => {
                if (!shuffle) toggleShuffle();
                playTracks(playlist.tracks, 0, { title: playlist.title, type: 'playlist', id: playlist.id });
              }}
            >
              <Shuffle size={14} />
              Shuffle
            </button>
          </div>
        )}
      </div>
      {playlist.tracks.length > 0 ? (
        <div className={seeAllTracks}>
          <TrackList
            tracks={playlist.tracks}
            variant="playlist"
            source={{ title: playlist.title, type: 'playlist', id: playlist.id }}
          />
        </div>
      ) : (
        <EmptyState
          title="No tracks here yet"
          detail="Play music in Violence to build this on-device playlist automatically."
        />
      )}
    </>
  );
}

/** Asks for the next page when [target] scrolls into view. */
function useLoadMore(onVisible: (() => void) | null) {
  const target = useRef<HTMLDivElement>(null);
  useEffect(() => {
    const node = target.current;
    if (!node || !onVisible) return;
    const observer = new IntersectionObserver((entries) => entries.some((e) => e.isIntersecting) && onVisible(), {
      rootMargin: '600px 0px',
    });
    observer.observe(node);
    return () => observer.disconnect();
  }, [onVisible]);
  return target;
}

/** A library section (prompt §5.3): Recently Played, Artists, Albums, Songs, Made for You, All Playlists, plus On-Device Smart Playlists. */
export default function LibraryPage() {
  const section = useParams().section ?? '';
  const { missing } = useYouTubeReady();
  const auth = useYtAuth();
  const signedIn = useSignedIn();
  const smartPlaylists = useSmartPlaylists();
  const isSmart = isSmartPlaylistId(section);
  const library = useLibrary(isLibrarySection(section) ? section : 'playlists');
  const loadMore = useLoadMore(
    library.hasNextPage && !library.isFetchingNextPage && !library.isFetchNextPageError
      ? () => void library.fetchNextPage()
      : null,
  );

  if (isSmart) {
    const playlist = smartPlaylists.find((p) => p.id === section)!;
    return <SmartPlaylistDetail playlist={playlist} />;
  }

  if (!isLibrarySection(section)) return <Navigate to="/home" replace />;
  const title = LIBRARY_SECTIONS[section].title;
  const showSmartShelf = section === 'playlists' || section === 'made-for-you';
  if (missing) {
    return (
      <>
        {showSmartShelf && (
          <>
            <PageHeader title={title} />
            <SmartPlaylistsSection playlists={smartPlaylists} />
          </>
        )}
        <NeedsExtension what="your library" />
      </>
    );
  }
  if (auth.state === 'ready' && !signedIn) {
    return (
      <>
        <PageHeader title={title} />
        {showSmartShelf && <SmartPlaylistsSection playlists={smartPlaylists} />}
        <EmptyState
          title="Sign in to see your library"
          detail="Violence uses the YouTube Music account this browser is signed in to. Sign in on music.youtube.com, then come back."
        />
      </>
    );
  }
  if (library.isError && !library.data) return <LoadError error={library.error} onRetry={() => void library.refetch()} />;
  if (!library.data) return <PlainSkeleton />;

  const grid = library.data.pages.flatMap((page) => page.data.grid);
  const tracks = library.data.pages.flatMap((page) => page.data.tracks);
  return (
    <>
      <PageHeader title={title} />
      {showSmartShelf && <SmartPlaylistsSection playlists={smartPlaylists} />}
      {!grid.length && !tracks.length && !showSmartShelf && <EmptyState title="Nothing here yet" />}
      {grid.length > 0 && (
        <ul className={seeAllGrid} data-wide={grid.every((i) => i.wide) || undefined}>
          {grid.map((item, i) => (
            <li key={`${item.id}-${i}`}>
              {item.kind === 'artist' ? (
                <CircleLockup item={item} />
              ) : item.wide ? (
                <VideoLockup item={item} />
              ) : (
                <SquareLockup item={item} />
              )}
            </li>
          ))}
        </ul>
      )}
      {tracks.length > 0 && (
        <div className={seeAllTracks}>
          <TrackList
            tracks={tracks}
            variant="playlist"
            source={{ title, type: 'library', id: section }}
            onNearEnd={
              library.hasNextPage && !library.isFetchingNextPage && !library.isFetchNextPageError
                ? () => void library.fetchNextPage()
                : undefined
            }
          />
        </div>
      )}
      {grid.length > 0 && <div ref={loadMore} aria-hidden="true" />}
      {library.isFetchNextPageError && <LoadMoreError onRetry={() => void library.fetchNextPage()} />}
    </>
  );
}
