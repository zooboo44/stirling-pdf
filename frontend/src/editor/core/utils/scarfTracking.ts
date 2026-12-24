/** Page-view tracking seam. This build ships no tracker, so every call is a no-op. */
export function setScarfConfig(
  _enabled: boolean | null,
  _consentChecker: (service: string, category: string) => boolean,
): void {}

export function firePixel(_pathname: string): void {}
