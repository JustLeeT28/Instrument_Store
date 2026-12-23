import { Link } from 'react-router-dom';
import { StoreIcon } from './StoreIcon';

export const Footer = () => (
  <footer className="site-footer">
    <div className="store-wrap">
      <div className="footer-links">
        <div className="footer-brand">
          <Link to="/">Duy <em>Nguyễn</em></Link>
          <p>Nhạc cụ và lớp học âm nhạc</p>
        </div>
        <nav aria-label="Cửa hàng">
          <h3>Cửa hàng</h3>
          <Link to="/products">Tất cả nhạc cụ</Link>
          <Link to="/favorite">Yêu thích</Link>
          <Link to="/cart">Giỏ hàng</Link>
        </nav>
        <nav aria-label="Học viện">
          <h3>Học viện</h3>
          <Link to="/courses">Khóa học</Link>
          <Link to="/schedule">Lịch học</Link>
        </nav>
        <nav aria-label="Tài khoản">
          <h3>Tài khoản</h3>
          <Link to="/profile">Hồ sơ</Link>
          <Link to="/orders">Đơn hàng</Link>
        </nav>
      </div>
      <div className="footer-base">© {new Date().getFullYear()} Duy Nguyễn <StoreIcon name="music" size={18} /></div>
    </div>
  </footer>
);
