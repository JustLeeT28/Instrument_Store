import { useEffect, useRef } from 'react';
import { useLocation } from 'react-router-dom';
import { StoreIcon } from './StoreIcon';

// Observe content blocks, leaving sticky controls and modal containers in place.
const blocks = [
  '.page-banner', '.product-tile', '.detail-gallery > *', '.detail-info > *',
  '.site-page :is(h1, article, .ac-heading, .ac-empty, .ac-line, .ac-tabs, .rv-card, [role="status"])',
  '.site-page main > section', '.site-page main > div > section.rounded-3xl',
  '.site-page form > div', '.site-page #shop-filters > div',
  '.site-page tbody > tr', '.site-page .text-3xl:is(h2)', '.site-page .text-2xl:is(h2)',
  '.site-page main > .rounded-2xl', '.site-page [data-reveal]', '.site-footer nav', '.footer-brand',
].join(',');

export function PageMotion() {
  const { pathname } = useLocation();
  const back = useRef<HTMLButtonElement>(null);

  useEffect(() => {
    const button = back.current!;
    const update = () => { button.hidden = window.scrollY < 560; };
    update();
    window.addEventListener('scroll', update, { passive: true });
    return () => window.removeEventListener('scroll', update);
  }, []);

  useEffect(() => {
    const root = document.querySelector('.site-shell');
    if (!root || !window.IntersectionObserver || !Element.prototype.animate) return;
    const reduced = window.matchMedia('(prefers-reduced-motion: reduce)');
    const observed = new WeakSet<Element>();
    const running = new Map<Element, Animation>();
    let lastScroll = window.scrollY;
    const observer = new IntersectionObserver(entries => {
      const scroll = window.scrollY;
      const movement = Math.sign(scroll - lastScroll);
      lastScroll = scroll;
      let index = 0;
      for (const { target, isIntersecting, boundingClientRect } of entries) {
        if (!isIntersecting || running.has(target) || reduced.matches || target.matches(':focus-within')) continue;
        const direction = movement || (boundingClientRect.top < 0 ? -1 : 1);
        const distance = target.tagName === 'TR' ? 8 : 24;
        const animation = target.animate([
          { opacity: 0.18, translate: `0 ${direction * distance}px` },
          { opacity: 1, translate: '0 0' },
        ], {
          duration: 470, delay: Math.min(index++, 4) * 42,
          easing: 'cubic-bezier(.2,.75,.25,1)', fill: 'backwards',
        });
        running.set(target, animation);
        animation.onfinish = () => running.delete(target);
      }
    });

    function track(node: Node, added: boolean) {
      if (!(node instanceof Element)) return;
      function visit(element: Element) {
        if (!added) {
          if (!observed.delete(element)) return;
          observer.unobserve(element);
          running.get(element)?.cancel();
          running.delete(element);
        } else if (!element.closest('.store-home, .fixed, [role="dialog"]') &&
                   !element.parentElement?.closest(blocks)) {
          observed.add(element);
          observer.observe(element);
        }
      }
      if (node.matches(blocks) || !added) visit(node);
      node.querySelectorAll(added ? blocks : '*').forEach(visit);
    }
    track(root, true);
    const stopMotion = () => {
      running.forEach(animation => animation.cancel());
      running.clear();
    };
    reduced.addEventListener('change', stopMotion);
    const mutations = new MutationObserver(records => {
      for (const record of records) {
        record.removedNodes.forEach(node => track(node, false));
        record.addedNodes.forEach(node => track(node, true));
      }
    });
    mutations.observe(root, { childList: true, subtree: true });
    return () => {
      mutations.disconnect();
      observer.disconnect();
      reduced.removeEventListener('change', stopMotion);
      stopMotion();
    };
  }, [pathname]);

  return <button ref={back} hidden type="button" className="back-top" aria-label="Về đầu trang"
    onClick={() => window.scrollTo({ top: 0, behavior: window.matchMedia('(prefers-reduced-motion: reduce)').matches ? 'instant' : 'smooth' })}>
    <StoreIcon name="arrow" size={19} />
  </button>;
}
