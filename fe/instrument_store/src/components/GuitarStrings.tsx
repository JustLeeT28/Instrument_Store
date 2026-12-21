import { useEffect, useRef } from 'react';
import { PerspectiveCamera, Vector3 } from 'three';

export default function GuitarStrings() {
  const ref = useRef<HTMLCanvasElement>(null);

  useEffect(() => {
    const canvas = ref.current;
    const ctx = canvas?.getContext('2d');
    if (!canvas || !ctx) return;

    const camera = new PerspectiveCamera(45, 1, 0.1, 20);
    camera.position.z = 5;
    camera.updateMatrixWorld();
    const halfHeight = camera.position.z * Math.tan(Math.PI / 8);
    const point = new Vector3();
    const reduced = matchMedia('(prefers-reduced-motion: reduce)');
    let visible = false;
    let frame = 0;

    let last = 0;
    let phase = 0;
    let width = 0;
    let height = 0;

    const resize = new ResizeObserver(([entry]) => {
      ({ width, height } = entry.contentRect);
      if (!width || !height) return;
      const ratio = Math.min(window.devicePixelRatio, 2);
      const w = Math.round(width * ratio);
      const h = Math.round(height * ratio);
      if (canvas.width !== w || canvas.height !== h) {
        canvas.width = w;
        canvas.height = h;
        ctx.setTransform(ratio, 0, 0, ratio, 0, 0);
        camera.aspect = width / height;
        camera.updateProjectionMatrix();
      }
    });
    resize.observe(canvas);

    const draw = (now: number) => {
      frame = requestAnimationFrame(draw);
      if (!width || !height || now - last < 32) return;
      // Keep the same tempo across refresh rates and resume without jumping.
      phase += Math.min(now - last, 64) * 0.00115;
      last = now;
      ctx.clearRect(0, 0, width, height);
      for (let i = 0; i < 6; i++) {
        ctx.beginPath();
        const offset = (i - 2.5) / 2.5;
        for (let j = 0; j <= 200; j++) {
          const x = j / 100 - 1;
          const angle = x * 7 + phase;
          const envelope = Math.sin(Math.PI * x) ** 2;
          const y = envelope * (0.82 * Math.sin(angle + offset * 0.85)
            + offset * 0.48 * Math.cos(angle * 1.5));
          const z = envelope * offset * Math.sin(angle) * 0.7;
          point.set(x * camera.aspect * halfHeight, y, z).project(camera);
          ctx.lineTo((1 + point.x) * width / 2, (1 - point.y) * height / 2);
        }
        ctx.strokeStyle = i % 2 ? '#a74c22aa' : '#d79449bb';
        ctx.lineWidth = 0.8 + i * 0.12;
        ctx.stroke();
      }
    };

    const update = () => {
      cancelAnimationFrame(frame);
      if (visible && !document.hidden && !reduced.matches) {
        last = performance.now();
        frame = requestAnimationFrame(draw);
      }
    };
    const observer = new IntersectionObserver(([entry]) => {
      visible = entry.isIntersecting;
      update();
    });
    observer.observe(canvas);
    document.addEventListener('visibilitychange', update);
    reduced.addEventListener('change', update);
    return () => {
      observer.disconnect();
      resize.disconnect();
      cancelAnimationFrame(frame);
      document.removeEventListener('visibilitychange', update);
      reduced.removeEventListener('change', update);
    };
  }, []);

  return <canvas ref={ref} />;
}
