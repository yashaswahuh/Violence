import { useEffect, useMemo, useRef, useState } from 'react';
import { useArtworkColor } from '@/lib/artworkColor';
import {
  PAUSED_ACTIVITY,
  PAUSED_SPEED_FACTOR,
  PixelfallPalettes,
  type PixelfallPalette,
} from '@/styles/pixelfall';
import { AccentMath, type StyleAccentSource } from '@/styles/violenceStyle';

export { PAUSED_ACTIVITY, PAUSED_SPEED_FACTOR };

/**
 * Resolves and holds a debounced 5-stop Pixelfall palette for [artworkUrl] so fast track skips
 * do not flash grey, supporting both True song-art colours and preset-leaning harmonies.
 */
export function useSongPixelfallPalette(
  artworkUrl: string | null | undefined,
  accentSource: StyleAccentSource,
  customColor: string,
  trueColors: boolean,
): PixelfallPalette {
  const [stableUrl, setStableUrl] = useState<string | null>(artworkUrl ?? null);
  useEffect(() => {
    const next = artworkUrl ?? null;
    if (next === stableUrl) return;
    const timer = setTimeout(() => setStableUrl(next), 350);
    return () => clearTimeout(timer);
  }, [artworkUrl, stableUrl]);

  const fromSong = accentSource === 'FROM_SONG';
  const artworkColor = useArtworkColor(fromSong ? stableUrl : null);

  const [heldSong, setHeldSong] = useState<PixelfallPalette | null>(null);
  const lastModeRef = useRef<boolean>(trueColors);

  useEffect(() => {
    if (!fromSong || !stableUrl) {
      setHeldSong(null);
      return;
    }
    if (!artworkColor) return;
    const primary = artworkColor.accentHex;
    const swatches = artworkColor.swatchesHex ?? (primary ? [primary] : []);
    if (swatches.length === 0) return;

    const next = trueColors
      ? PixelfallPalettes.fromTrueArtwork(swatches[0]!, swatches.slice(1))
      : PixelfallPalettes.from(swatches[0]!, swatches.slice(1));

    const modeChanged = lastModeRef.current !== trueColors;
    lastModeRef.current = trueColors;

    setHeldSong((prev) => {
      if (
        !prev ||
        modeChanged ||
        !AccentMath.isNegligibleChange(
          AccentMath.hexToRgb(prev.vivid),
          AccentMath.hexToRgb(next.vivid),
        ) ||
        !AccentMath.isNegligibleChange(
          AccentMath.hexToRgb(prev.deepGlow),
          AccentMath.hexToRgb(next.deepGlow),
        )
      ) {
        return next;
      }
      return prev;
    });
  }, [fromSong, stableUrl, artworkColor, trueColors]);

  return useMemo(
    () => PixelfallPalettes.resolve(accentSource, heldSong, customColor, trueColors),
    [accentSource, heldSong, customColor, trueColors],
  );
}
