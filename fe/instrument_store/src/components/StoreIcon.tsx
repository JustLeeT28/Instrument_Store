const paths = {
  mail: 'M3 5h18v14H3zM3 6l9 7 9-7',
  expand: 'M9 4H4v5m11-5h5v5M4 15v5h5m11-5v5h-5',
  play_arrow: 'M6 3v18l15-9z',
  star: 'm12 2 3 6.4 7 1-5 5 1.2 7-6.2-3.3-6.2 3.3 1.2-7-5-5 7-1z',
  chevron_right: 'm9 6 6 6-6 6',
  arrow_back: 'M21 12H3l7-7m-7 7 7 7',
  arrow_upward: 'M12 21V3l-7 7m7-7 7 7',
  arrow_downward: 'M12 3v18l-7-7m7 7 7-7',
  check: 'm4 12 5 5L20 6',
  add: 'M4 12h16M12 4v16',
  remove: 'M4 12h16',
  lock: 'M5 10h14v11H5zM8 10V7a4 4 0 0 1 8 0v3M12 14v3',
  lock_open: 'M5 10h14v11H5zM8 10V7a4 4 0 0 1 8 0M12 14v3',
  schedule: 'M22 12a10 10 0 1 1-20 0 10 10 0 1 1 20 0ZM12 6v6l4 2',
  hourglass_empty: 'M6 3h12v4l-5 5 5 5v4H6v-4l5-5-5-5z',
  check_circle: 'M22 12a10 10 0 1 1-20 0 10 10 0 1 1 20 0Zm-15 0 3 3 7-7',
  replay: 'M4 5v6h6M4 11a8 8 0 1 1 2 7',
  edit: 'm15 5 4 4M4 16 17 3l4 4L8 20l-5 1z',
  delete: 'M3 6h18M9 6V3h6v3M6 6l1 15h10l1-15m-8 4v7m4-7v7',
  cloud_upload: 'M7 18a5 5 0 0 1-1-10 7 7 0 0 1 13 2 4 4 0 0 1-1 8M12 21V10l-4 4m4-4 4 4',
  auto_awesome: 'm10 4 2 7 6 2-6 2-2 7-2-7-6-2 6-2zM19 2v6m-3-3h6',

  bell: 'M18 9a6 6 0 0 0-12 0c0 5-2 6-2 8h16c0-2-2-3-2-8Zm-8 11a2.5 2.5 0 0 0 4 0M12 2v1',
  music: 'M9 17V6l11-3v12M9 9l11-3M9 17a3 3 0 1 1-6 0 3 3 0 1 1 6 0Zm11-2a3 3 0 1 1-6 0 3 3 0 1 1 6 0Z',
  calendar: 'M4 5h16v16H4zM8 3v4m8-4v4M4 10h16M8 14h2m4 0h2m-8 3h2',
  menu: 'M3 6h18M3 12h18M3 18h12',
  close: 'M5 5l14 14M19 5 5 19',
  down: 'm6 9 6 6 6-6',
  arrow: 'M3 12h18m-7-7 7 7-7 7',
  search: 'M17.5 10.5a7 7 0 1 1-14 0 7 7 0 0 1 14 0ZM16 16l5 5',
  heart: 'M12 21 3.6 12.5C-1.6 6.7 6.4-.8 12 5.5 17.6-.8 25.6 6.7 20.4 12.5Z',
  bag: 'M4 7h16l1 14H3L4 7Zm4 2V6a4 4 0 0 1 8 0v3',
  user: 'M16 7a4 4 0 1 1-8 0 4 4 0 1 1 8 0ZM4 21a8 7 0 0 1 16 0',
  orders: 'm3 7 9-5 9 5v10l-9 5-9-5V7Zm0 0 9 5 9-5m-9 5v10M7.5 4.5l9 5V14',
  logout: 'M10 3H4v18h6m-1-9h12l-5-5m5 5-5 5',
  home: 'm2 11 10-9 10 9M5 9v12h5v-7h4v7h5V9',
  grid: 'M3 3h7v7H3zM14 3h7v7h-7zM3 14h7v7H3zM14 14h7v7h-7z',
  verify: 'M12 2 3 6v5c0 5 4 9 9 11 5-2 9-6 9-11V6zM8 12l3 3 5-6',
  support: 'M3 15v-4a9 9 0 0 1 18 0v5a5 5 0 0 1-5 5h-4M3 11h4v7H5a2 2 0 0 1-2-2zm18 0h-4v7h2',
  truck: 'M5 18H2V5h13v13H9m6-10h4l3 5v5h-2m-5-5h7M9 18a2 2 0 1 1-4 0 2 2 0 0 1 4 0Zm11 0a2 2 0 1 1-4 0 2 2 0 0 1 4 0Z',
  filter: 'M3 7h4m4 0h10M3 17h10m4 0h4M11 7a2 2 0 1 1-4 0 2 2 0 0 1 4 0Zm6 10a2 2 0 1 1-4 0 2 2 0 0 1 4 0Z',
};

export type IconName = keyof typeof paths;

export function StoreIcon({ name, size = 22, className, filled }: {
  name: IconName;
  size?: number | string;
  className?: string;
  filled?: boolean;
}) {
  return <svg className={className} aria-hidden="true" width={size} height={size} viewBox="0 0 24 24" fill={filled || name === 'star' ? 'currentColor' : 'none'} stroke="currentColor"
    strokeWidth="1.75" strokeLinecap="round" strokeLinejoin="round"><path d={paths[name]} /></svg>;
}
