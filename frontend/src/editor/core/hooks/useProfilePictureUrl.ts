/** Null: accounts have no profile picture, so the avatar shows an initial. */
export function useProfilePictureUrl(): string | null {
  return null;
}

/** Whether the current user's initial picture lookup is still pending. */
export function useProfilePictureLoading(): boolean {
  return false;
}
