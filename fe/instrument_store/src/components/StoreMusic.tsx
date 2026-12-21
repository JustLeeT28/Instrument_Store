import { useEffect, useRef, useState } from 'react';

// Open voicings in MIDI pitches, played as a single quiet piano texture.
const chords = [
  [48, 55, 62, 64, 71], [47, 55, 59, 62, 69],
  [45, 52, 59, 60, 67], [41, 53, 57, 64, 67],
  [50, 57, 60, 65, 69], [43, 55, 59, 62, 69],
  [40, 52, 55, 60, 67], [41, 53, 60, 64, 69],
];
const patterns = [
  [0, 1, 2, 3, -1, 4, 3, -1],
  [0, 1, 3, -1, 4, 2, -1, -1],
  [0, -1, 1, 2, 4, -1, 3, -1],
];

function createPlayer(onPlaying: (playing: boolean) => void) {
  const context = new AudioContext();
  const master = context.createGain();
  master.gain.value = 0.42;
  master.connect(context.destination);
  const delay = context.createDelay();
  delay.delayTime.value = 0.48;
  const echo = context.createGain();
  echo.gain.value = 0.13;
  delay.connect(echo);
  echo.connect(master);
  echo.connect(delay);

  function note(pitch: number, start: number, level: number, length: number, pan: number) {
    const position = context.createStereoPanner();
    position.pan.value = pan;
    position.connect(master);
    position.connect(delay);
    const fundamental = 440 * 2 ** ((pitch - 69) / 12);
    // Higher partials decay faster than the fundamental.
    [1, 0.3, 0.11, 0.035].forEach((weight, i) => {
      const osc = context.createOscillator();
      const gain = context.createGain();
      const end = start + length / (1 + i * 0.55);
      osc.frequency.value = fundamental * (i + 1) * (1 + i * i * 0.00012);
      gain.gain.setValueAtTime(0, start);
      gain.gain.linearRampToValueAtTime(level * weight, start + 0.018);
      gain.gain.exponentialRampToValueAtTime(0.0001, end);
      osc.connect(gain).connect(position);
      osc.start(start);
      osc.stop(end);
    });
  }

  let step = 0;
  let next = context.currentTime + 0.06;
  let timer: number | undefined;
  function schedule() {
    if (context.state !== 'running') return;
    next = Math.max(next, context.currentTime);
    while (next < context.currentTime + 0.35) {
      const bar = Math.floor(step / 8);
      const beat = step % 8;
      const key = patterns[bar % patterns.length][beat];
      if (key >= 0) {
        const pitch = chords[bar % chords.length][key];
        const level = key === 0 ? 0.21 : 0.13 + 0.025 * Math.sin(step);
        note(pitch, next, level, key === 0 ? 4.6 : 3.5, (key - 2) * 0.11);
      }
      step++;
      next += 0.48 + (beat % 2 ? -0.025 : 0.025);
    }
  }

  let disposed = false;
  function sync() {
    if (disposed) return;
    const running = context.state === 'running' && !document.hidden;
    onPlaying(running);
    window.clearInterval(timer);
    if (running) {
      schedule();
      timer = window.setInterval(schedule, 120);
    }
  }
  context.onstatechange = sync;
  return {
    resume() {
      if (context.state === 'running') sync();
      else void context.resume().then(sync).catch(() => onPlaying(false));
    },
    pause() {
      void context.suspend().catch(() => {});
    },
    dispose() {
      disposed = true;
      context.onstatechange = null;
      window.clearInterval(timer);
      void context.close();
    },
  };
}

export function StoreMusic() {
  const button = useRef<HTMLButtonElement>(null);
  const [playing, setPlaying] = useState(false);

  useEffect(() => {
    const control = button.current;
    if (!control || !window.AudioContext) return;
    let player: ReturnType<typeof createPlayer> | undefined;
    let muted = sessionStorage.getItem('music-muted') === 'yes';
    let running = false;

    function start() {
      if (muted || running || document.hidden) return;
      try {
        player ??= createPlayer(active => {
          running = active;
          setPlaying(active);
        });
        player.resume();
      } catch {
        // Audio services may be unavailable. Retry on a user gesture.
        player = undefined;
      }
    }
    function gesture(event: Event) {
      if (event instanceof PointerEvent && event.type === 'pointerdown' && event.pointerType !== 'mouse') return;
      if (event.target instanceof Node && control?.contains(event.target)) return;
      start();
    }
    function toggle() {
      muted = running;
      sessionStorage.setItem('music-muted', muted ? 'yes' : 'no');
      if (muted) player?.pause();
      else start();
    }
    function visibility() {
      if (document.hidden) {
        running = false;
        player?.pause();
      }
      else start();
    }

    // Mouse activation happens on press, touch activation on release.
    const gestures = ['pointerdown', 'pointerup', 'click', 'keydown'];
    control.addEventListener('click', toggle);
    document.addEventListener('visibilitychange', visibility);
    gestures.forEach(type => document.addEventListener(type, gesture, true));
    const frame = requestAnimationFrame(start);
    return () => {
      cancelAnimationFrame(frame);
      control.removeEventListener('click', toggle);
      document.removeEventListener('visibilitychange', visibility);
      gestures.forEach(type => document.removeEventListener(type, gesture, true));
      player?.dispose();
    };
  }, []);

  const label = playing ? 'Tắt tiếng piano' : 'Bật tiếng piano';
  return <button type="button" className="mh-action" ref={button} aria-label={label} title={label}>
    <svg width="21" height="21" viewBox="0 0 24 24" fill="none" stroke="currentColor"
      strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <path d="M3 9h4l5-4v14l-5-4H3z" />
      <path d={playing ? 'M16 8a6 6 0 0 1 0 8m3-11a10 10 0 0 1 0 14' : 'm16 10 5 5m0-5-5 5'} />
    </svg>
  </button>;
}
