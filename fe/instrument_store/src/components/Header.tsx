import { NotificationBell } from './NotificationBell';
import { StoreMusic } from './StoreMusic';
import { Link, NavLink, useLocation, useNavigate } from 'react-router-dom';
import { useEffect, useRef, useState } from 'react';
import { fetchCurrentUser, isAuthenticated, logout } from '../services/auth';
import { fetchCart } from '../services/cart';
import { fetchCategories, getCachedCategories, type Category } from '../services/categories';
import { StoreIcon } from './StoreIcon';
import './Header.css';

function Brand() {
  return (
    <Link to="/" className="mh-brand" aria-label="Duy Nguyễn – Trang chủ">
      <span>Duy <em>Nguyễn</em></span>
    </Link>
  );
}

function Search({ initial, focus = false }: { initial: string; focus?: boolean }) {
  const navigate = useNavigate();
  return (
    <form role="search" className="mh-search" onSubmit={e => {
      e.preventDefault();
      const query = String(new FormData(e.currentTarget).get('search') ?? '').trim();
      navigate(query ? '/products?search=' + encodeURIComponent(query) : '/products');
    }}>
      <button type="submit" aria-label="Tìm kiếm"><StoreIcon name="search" size={20} /></button>
      <input key={initial} type="search" name="search" defaultValue={initial} autoFocus={focus}
        aria-label="Tìm kiếm nhạc cụ" placeholder="Tìm kiếm nhạc cụ…" maxLength={100} />
    </form>
  );
}

function useShopSession() {
  const [session,changeSession] = useState(0);
  const [signedIn, setSignedIn] = useState(isAuthenticated);
  const [admin, setAdmin] = useState(false);
  const [count, setCount] = useState(0);
  useEffect(() => {
    let request = 0;
    let previous: string | null = null;
    const sync = () => {
      const token = isAuthenticated() ? localStorage.getItem('token') : null;
      const id = ++request;
      setSignedIn(!!token);
      if (token !== previous) {
        changeSession(n=>n+1);
        setAdmin(false);
        setCount(0);
        previous = token;
      }
      if (!token) return;
      fetchCurrentUser().then(user => {
        if (request === id) setAdmin(user.role === 'ADMIN');
      }).catch(() => {});
      fetchCart().then(cart => {
        if (request === id) setCount(cart.itemCount);
      }).catch(() => {});
    };
    const cartChanged = (event: Event) => setCount((event as CustomEvent<number>).detail);
    sync();
    const timer = window.setInterval(() => { if (!isAuthenticated() && previous) sync(); }, 60000);
    window.addEventListener('focus', sync);
    window.addEventListener('storage', sync);
    window.addEventListener('auth-change', sync);
    window.addEventListener('cart-change', cartChanged);
    return () => {
      request++;
      window.clearInterval(timer);
      window.removeEventListener('focus', sync);
      window.removeEventListener('storage', sync);
      window.removeEventListener('auth-change', sync);
      window.removeEventListener('cart-change', cartChanged);
    };
  }, []);
  return { signedIn, admin, count, session };
}

export function Header() {
  const { signedIn, admin, count, session } = useShopSession();
  const location = useLocation();
  const navigate = useNavigate();
  const [categories, setCategories] = useState<Category[]>(getCachedCategories);
  const [panel, setPanel] = useState<'products' | 'account' | 'search' | 'notifications' | null>(null);
  const drawer = useRef<HTMLDialogElement>(null);
  const header = useRef<HTMLElement>(null);
  const catalogButton = useRef<HTMLButtonElement>(null);
  const leaveTimer = useRef<number | undefined>(undefined);
  const trigger = useRef<HTMLButtonElement | null>(null);
  const params = new URLSearchParams(location.search);
  const query = params.get('search') ?? '';
  const selectedCategory = location.pathname === '/products' ? params.get('category') : null;
  const close = () => { trigger.current = null; setPanel(null); drawer.current?.close(); };

  const leaveCatalog = () => {
    if (trigger.current !== catalogButton.current) return;
    trigger.current = null;
    setPanel(null);
  };

  useEffect(() => {
    let active = true;
    fetchCategories().then(data => { if (active) setCategories(data); }).catch(() => {});
    return () => { active = false; };
  }, []);

  useEffect(() => {
    const dismiss = (e: Event) => {
      if (e.target instanceof Node && !header.current?.contains(e.target)) close();
    };
    const escape = (e: KeyboardEvent) => {
      if (e.key === 'Escape' && !drawer.current?.open && trigger.current) {
        setPanel(null);
        trigger.current.focus();
        trigger.current = null;
      }
    };
    const breakpoint = window.matchMedia('(min-width: 1200px)');
    document.addEventListener('pointerdown', dismiss);
    document.addEventListener('focusin', dismiss);
    document.addEventListener('keydown', escape);
    breakpoint.addEventListener('change', close);
    return () => {
      document.removeEventListener('pointerdown', dismiss);
      document.removeEventListener('focusin', dismiss);
      document.removeEventListener('keydown', escape);
      breakpoint.removeEventListener('change', close);
      window.clearTimeout(leaveTimer.current);
    };
  }, []);

  useEffect(() => {
    const onBack = () => close();
    window.addEventListener('popstate', onBack);
    return () => window.removeEventListener('popstate', onBack);
  }, []);

  const toggle = (name: NonNullable<typeof panel>, button: HTMLButtonElement) => {
    trigger.current = panel === name ? null : button;
    setPanel(panel === name ? null : name);
  };
  const privatePath = (path: string) => signedIn ? path : '/login';
  const catalogue = categories.map(category => (
    <Link key={category.id} to={'/products?category=' + encodeURIComponent(category.name)}
      aria-current={selectedCategory === category.name ? 'page' : undefined}>
      {category.name}
    </Link>
  ));
  const account = signedIn ? <>
    <Link to="/profile"><StoreIcon name="user" />Tài khoản</Link>
    {admin && <Link to="/admin"><StoreIcon name="grid" />Quản trị cửa hàng</Link>}
    <button onClick={() => { close(); logout(); navigate('/'); }}><StoreIcon name="logout" />Đăng xuất</button>
  </> : <>
    <Link to="/login"><StoreIcon name="user" />Đăng nhập</Link>
    <Link to="/register">Tạo tài khoản<StoreIcon name="arrow" size={18} /></Link>
  </>;
  return (
    <header ref={header} className="mh-header" onSubmit={close}
      onClick={e => { if ((e.target as Element).closest('a')) close(); }}>
      <div className="mh-bar">
        <button className="mh-action mh-mobile" aria-label="Mở menu" aria-haspopup="dialog" onClick={() => {
          setPanel(null); drawer.current?.showModal();
        }}><StoreIcon name="menu" /></button>
        <Brand />
        <nav aria-label="Điều hướng chính" className="mh-nav">
          <NavLink to="/" end>Trang chủ</NavLink>
          <div className="mh-catalog"
            onPointerEnter={event => {
              if (event.pointerType !== 'mouse') return;
              window.clearTimeout(leaveTimer.current);
              if (panel === null && catalogButton.current) toggle('products', catalogButton.current);
            }}
            onPointerLeave={event => {
              if (event.pointerType !== 'mouse') return;
              const catalog = event.currentTarget;
              window.clearTimeout(leaveTimer.current);
              leaveTimer.current = window.setTimeout(() => {
                if (!catalog.querySelector(':focus-visible')) leaveCatalog();
              }, 160);
            }}
            onBlur={event => {
              if (!event.currentTarget.contains(event.relatedTarget)) leaveCatalog();
            }}>
            <NavLink to="/products" className={location.pathname.startsWith('/product/') ? 'active' : undefined}>Sản phẩm</NavLink>
            <button ref={catalogButton} aria-label="Danh mục sản phẩm" aria-expanded={panel === 'products'} aria-controls="mh-categories"
              onClick={e => toggle('products', e.currentTarget)}><StoreIcon name="down" size={16} /></button>
            {panel === 'products' && <div className="mh-panel mh-categories" id="mh-categories">
              <Link className="mh-all" to="/products">Tất cả sản phẩm<StoreIcon name="arrow" size={18} /></Link>
              <div>{catalogue}</div>
            </div>}
          </div>
          <NavLink to="/courses">Khóa học</NavLink>
          <NavLink to="/schedule">Lịch học</NavLink>
          <Link to={privatePath('/orders')} className={location.pathname.startsWith('/orders') ? 'active' : ''}>Đơn hàng</Link>
        </nav>
        <div className="mh-tools">
          <Search initial={query} />
          {!location.pathname.startsWith('/admin') && <StoreMusic />}
          <button className="mh-action mh-mobile" aria-label="Mở tìm kiếm" aria-expanded={panel === 'search'}
            onClick={e => toggle('search', e.currentTarget)}><StoreIcon name={panel === 'search' ? 'close' : 'search'} /></button>
          <Link aria-label="Yêu thích" title="Yêu thích" className="mh-action mh-wide" to={privatePath('/favorite')}><StoreIcon name="heart" /></Link>
          {signedIn && <NotificationBell key={session} open={panel==='notifications'} close={close}
            toggle={button=>toggle('notifications',button)}/>}
          <Link aria-label={count ? 'Giỏ hàng, ' + count + ' sản phẩm' : 'Giỏ hàng'} title="Giỏ hàng" className="mh-action" to={privatePath('/cart')}>
            <StoreIcon name="bag" />{count > 0 && <span className="mh-count">{count > 99 ? '99+' : count}</span>}
          </Link>
          <div className="mh-account mh-wide">
            {signedIn ? <button className="mh-action" aria-label="Tài khoản" aria-expanded={panel === 'account'}
              onClick={e => toggle('account', e.currentTarget)}><StoreIcon name="user" /></button>
              : <Link to="/login" className="mh-signin"><StoreIcon name="user" size={18} />Đăng nhập</Link>}
            {panel === 'account' && <div className="mh-panel mh-list">{account}</div>}
          </div>
        </div>
      </div>
      {panel === 'search' && <div className="mh-search-row"><Search initial={query} focus /></div>}
      <dialog className="mh-drawer" aria-label="Menu chính" ref={drawer} onClick={e => {
        if (e.target === drawer.current) close();
      }}>
        <div className="mh-sheet">
          <div className="mh-sheet-top"><Brand /><button className="mh-action" aria-label="Đóng menu" onClick={close}><StoreIcon name="close" /></button></div>
          <Search initial={query} />
          <nav className="mh-list" aria-label="Điều hướng di động">
            <NavLink to="/" end><StoreIcon name="home" />Trang chủ</NavLink>
            <details open={location.pathname.startsWith('/product') || undefined}>
              <summary><StoreIcon name="grid" />Sản phẩm<StoreIcon name="down" size={18} /></summary>
              <Link to="/products">Tất cả sản phẩm</Link>{catalogue}
            </details>
            <NavLink to="/courses"><StoreIcon name="music" />Khóa học</NavLink>
            <NavLink to="/schedule"><StoreIcon name="calendar" />Lịch học</NavLink>
            <hr /><Link to={privatePath('/orders')} aria-current={location.pathname.startsWith('/orders') ? 'page' : undefined}><StoreIcon name="orders" />Đơn hàng</Link>
            <Link to={privatePath('/favorite')} aria-current={location.pathname === '/favorite' ? 'page' : undefined}><StoreIcon name="heart" />Yêu thích</Link>
            <Link to={privatePath('/cart')} aria-current={location.pathname === '/cart' ? 'page' : undefined}><StoreIcon name="bag" />Giỏ hàng {count > 0 && '(' + count + ')'}</Link>
            <hr />{account}
          </nav>
        </div>
      </dialog>
    </header>
  );
}
