import type { SyntheticEvent } from 'react';

export const PLACEHOLDER_IMAGE = '/instrument.svg';

export function showImageFallback({ currentTarget }: SyntheticEvent<HTMLImageElement>) {
  if (currentTarget.getAttribute('src') !== PLACEHOLDER_IMAGE) currentTarget.src = PLACEHOLDER_IMAGE;
}
