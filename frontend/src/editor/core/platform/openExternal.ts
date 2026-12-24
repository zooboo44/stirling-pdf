/** Opens a link outside the app, in a new tab. */
export const openExternal = async (url: string): Promise<void> => {
  window.open(url, "_blank", "noopener,noreferrer");
};
