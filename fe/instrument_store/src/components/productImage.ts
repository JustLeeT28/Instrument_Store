import type { ImgHTMLAttributes, SyntheticEvent } from 'react';

export const PLACEHOLDER_IMAGE = '/instrument.svg';

// Only transform versioned originals returned by the Cloudinary upload API.
const originalUpload = /^https:\/\/res\.cloudinary\.com\/[\w-]+\/image\/upload\/(?=v\d+\/)/;
const layouts = {
  card: 'auto, (min-width: 1536px) 340px, (min-width: 1024px) 35vw, 50vw',
  detail: '(min-width: 1280px) 640px, (min-width: 960px) 50vw, 100vw',
  thumbnail: 'auto, 72px',
  cart: 'auto, 144px',
  small: 'auto, 80px',
};
const widths = [96, 160, 240, 320, 480, 640, 800, 1024, 1280, 1600];

export function productImageProps(
  url: string | null | undefined,
  layout: keyof typeof layouts,
): ImgHTMLAttributes<HTMLImageElement> {
  const src = url || PLACEHOLDER_IMAGE;
  const detail = layout === 'detail';
  const base = src.match(originalUpload)?.[0];
  const srcSet = base && widths.map(width =>
    src.replace(base, base + 'c_limit,w_' + width + ',f_auto,q_auto/') + ' ' + width + 'w'
  ).join(', ');

  return {
    loading: detail ? 'eager' : 'lazy',
    fetchPriority: detail ? 'high' : 'auto',
    decoding: 'async',
    sizes: srcSet ? layouts[layout] : undefined,
    srcSet,
    src,
    onError: showImageFallback,
  };
}

function showImageFallback({ currentTarget }: SyntheticEvent<HTMLImageElement>) {
  // Removing srcset retries the original URL if the CDN rejects a transformation.
  if (currentTarget.hasAttribute('srcset')) {
    currentTarget.removeAttribute('srcset');
  } else if (currentTarget.getAttribute('src') !== PLACEHOLDER_IMAGE) {
    currentTarget.src = PLACEHOLDER_IMAGE;
  }
}
