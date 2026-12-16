export function readCheckoutSelection(state: unknown): string[] | null {
  if (!state || typeof state !== 'object' || !('selectedProductIds' in state)) {
    return null;
  }

  const ids = state.selectedProductIds;
  return Array.isArray(ids) && ids.every((id) => typeof id === 'string') ? ids : null;
}
