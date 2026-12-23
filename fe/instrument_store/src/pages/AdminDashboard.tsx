import { useEffect, useState } from 'react';
import { Link, NavLink, Outlet, useNavigate } from 'react-router-dom';
import { fetchCurrentUser, logout } from '../services/auth';
import { StoreIcon } from '../components/StoreIcon';
import { queue } from '../services/cancellations';

export function AdminDashboard() {
  const [userName, setUserName] = useState<string | null>(null);
  const navigate = useNavigate();
  const [open, setOpen] = useState(false);
  const [pending, setPending] = useState(0);

  useEffect(() => {
    let live = true;
    const refresh = () => queue().then(data => { if (live) setPending(data.pending); }).catch(() => {});
    refresh();
    const timer = window.setInterval(refresh, 60000);
    window.addEventListener('cancellations-changed', refresh);
    return () => {
      live = false;
      window.clearInterval(timer);
      window.removeEventListener('cancellations-changed', refresh);
    };
  }, []);

  useEffect(() => {
    let mounted = true;
    fetchCurrentUser().then(user => {
      if (!mounted) return;
      setUserName(user.fullName || user.email);
    });

    return () => {
      mounted = false;
    };
  }, []);

  function handleLogout() {
    logout();
    navigate('/');
  }

  const navClass = ({ isActive }: { isActive: boolean }) =>
    isActive ? 'block rounded-lg bg-orange-50 p-3 font-semibold text-orange-900' : 'block rounded-lg p-3 hover:bg-stone-100';

  return (
    <div className="flex min-h-screen flex-col bg-stone-50 text-left lg:flex-row">
      <aside className="w-full shrink-0 border-b bg-white lg:w-60 lg:border-r">
        <div className="flex items-center justify-between gap-2 p-4 lg:border-b">
          <div className="min-w-0">
            <Link to="/admin" onClick={() => setOpen(false)} className="font-noto-serif text-lg font-bold">Quản trị cửa hàng</Link>
            <div className="truncate text-sm text-stone-500">{userName}</div>
          </div>
          <button type="button" className="flex shrink-0 items-center gap-1 rounded-lg border p-3 text-sm lg:hidden"
            onClick={() => setOpen(value => !value)} aria-expanded={open} aria-controls="admin-nav">
            Quản lý <StoreIcon name={open ? 'close' : 'down'} size={16} />
          </button>
        </div>
        <nav aria-label="Quản trị" id="admin-nav" onClick={e => { if ((e.target as Element).closest('a')) setOpen(false); }}
          className={`space-y-1 p-3 text-sm lg:block ${open ? 'block' : 'hidden'}`}>
          <NavLink to="/admin" end className={navClass}><StoreIcon name="grid" size={18} />Tổng quan</NavLink>
          <NavLink to="/admin/users" className={navClass}><StoreIcon name="user" size={18} />Quản lý tài khoản</NavLink>
          <NavLink to="/admin/academy" className={navClass}><StoreIcon name="calendar" size={18} />Khóa học &amp; Lịch học</NavLink>
          <NavLink to="/admin/products" className={navClass}><StoreIcon name="music" size={18} />Quản lý sản phẩm</NavLink>
          <NavLink to="/admin/categories" className={navClass}><StoreIcon name="menu" size={18} />Quản lý danh mục</NavLink>
          <NavLink to="/admin/vouchers" className={navClass}><StoreIcon name="verify" size={18} />Quản lý voucher</NavLink>
          <NavLink to="/admin/orders" className={navClass}><StoreIcon name="orders" size={18} />Quản lý đơn hàng</NavLink>
          <NavLink to="/admin/cancellations" className={navClass}><StoreIcon name="support" size={18} />Hủy đơn &amp; Hoàn tiền
            {pending > 0 && <span className="ml-1 rounded-full bg-amber-100 px-2 py-1 text-xs font-bold text-amber-900">{pending}</span>}
          </NavLink>
          <NavLink to="/" className="block rounded p-2 hover:bg-gray-50">Quay về trang chủ</NavLink>
          <button onClick={handleLogout} className="w-full rounded p-2 text-left hover:bg-gray-50">Đăng xuất</button>
        </nav>
      </aside>
      <main className="min-w-0 flex-1 overflow-x-auto p-4 lg:p-6">
        <Outlet />
      </main>
    </div>
  );
}

export default AdminDashboard;
