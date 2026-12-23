import { lazy, Suspense, useEffect, useLayoutEffect, useRef, useState } from 'react';
import { StoreIcon } from '../components/StoreIcon';
import { fetchProductCards } from '../services/products';
import './HomePage.css';
import { academy, type Teacher } from '../services/academy';
import { Link } from 'react-router-dom';
import { ProductCard } from '../components/ProductCard';
import type { Product } from '../components/ProductCard';

import { PLACEHOLDER_IMAGE } from '../components/productImage';

const GuitarStrings = lazy(() => import('../components/GuitarStrings'));

const storeBenefits = [
  { title: 'Sản phẩm chọn lọc', text: 'Nhạc cụ từ các thương hiệu uy tín, có thông tin rõ ràng.' },
  { title: 'Tư vấn theo nhu cầu', text: 'Chọn đàn học tập, biểu diễn hoặc phòng thu theo ngân sách.' },
  { title: 'Giao hàng toàn quốc', text: 'Đóng gói cẩn thận, hỗ trợ kiểm tra khi nhận hàng.' },
];

export const HomePage = () => {
  const [featuredLoading, setFeaturedLoading] = useState(true);
  const [featuredProducts, setFeaturedProducts] = useState<Product[]>([]);

  const [teachers,setTeachers] = useState<Teacher[]>([]);
  useEffect(() => {
    let live = true;
    academy<Teacher[]>('/teachers').then(data => {
      if (live) setTeachers(data);
    }).catch(() => { /* The storefront can still render without the directory. */ });
    return () => { live = false; };
  }, []);

  const page = useRef<HTMLDivElement>(null);

  useLayoutEffect(() => {
    const root = page.current;
    if (!root || !('IntersectionObserver' in window)) return;

    const observer = new IntersectionObserver(entries => {
      // Re-arm only after a full exit, even if scrolling changes direction midway.
      const entering = entries.filter(entry => {
        const element = entry.target as HTMLElement;
        if (!entry.isIntersecting) {
          element.dataset.arrival = 'waiting';
          return false;
        }
        return element.dataset.arrival !== 'shown';
      });

      const fromTop = (entry: IntersectionObserverEntry) =>
        entry.boundingClientRect.top < (entry.rootBounds?.top ?? 0);
      // Play a row in reverse order on the way back up.
      if (entering.length && fromTop(entering[0])) entering.reverse();
      entering.forEach((entry, order) => {
        const element = entry.target as HTMLElement;
        element.style.setProperty('--arrival', Math.min(order, 4) * 90 + 'ms');
        element.dataset.from = fromTop(entry) ? 'top' : 'bottom';
        element.dataset.arrival = 'shown';
      });
    });

    // Keep observing visible sections when the product cards finish loading.
    const elements = root.querySelectorAll<HTMLElement>(
      '.store-benefit, .store-reveal, .store-cards > div, .store-photo > img, .store-sequence > *'
    );
    elements.forEach(element => {
      element.dataset.arrival ??= 'waiting';
      observer.observe(element);
    });
    return () => observer.disconnect();
  }, [featuredProducts, teachers]);

  useEffect(() => {
    let mounted = true;

    const loadFeaturedProducts = async () => {
      try {
        const data = await fetchProductCards(undefined, 4);

        const products = data.slice(0, 4).map((p) => ({
          id: p.id,
          slug: p.slug,
          name: p.name,
          brand: p.brand ?? p.category ?? 'Unknown',
          price: p.price ?? 0,
          image: p.image || p.images?.[0] || PLACEHOLDER_IMAGE,
          images: Array.isArray(p.images) ? p.images : [],
          rating: p.rating ?? undefined,
          badge: p.badge ?? undefined,
        }));

        if (mounted) setFeaturedProducts(products);
      } catch (error) {
        console.error('Featured products fetch error:', error);
      } finally {
        if (mounted) setFeaturedLoading(false);
      }
    };

    loadFeaturedProducts();

    return () => { mounted = false; };
  }, []);

  return (
    <div ref={page} className="store-home min-h-screen bg-white w-full">
      <section className="store-intro" aria-labelledby="store-title">
        <img onError={event => { event.currentTarget.hidden = true; }} alt="" fetchPriority="high" src="https://images.unsplash.com/photo-1510915361894-db8b60106cb1?auto=format&fit=crop&w=1800&q=85" />
        <div className="store-wrap">
          <div className="store-kicker">Cửa hàng nhạc cụ</div>
          <h1 id="store-title">Tìm nhạc cụ phù hợp<br />cho <em>cách bạn chơi.</em></h1>
          <p>Khám phá guitar, piano, violin và phụ kiện. Chọn theo phong cách chơi, nhu cầu và ngân sách của bạn.</p>
          <div className="store-actions">
            <Link to="/products">Xem sản phẩm <StoreIcon name="arrow" size={19} /></Link>
            <Link to="/products?sort=price-asc">Mua theo ngân sách</Link>
          </div>
        </div>
      </section>
      <section className="store-benefits" aria-label="Dịch vụ cửa hàng">
        <div className="store-wrap">
          {storeBenefits.map((item, i) => (
            <div key={item.title} className="store-benefit">
              <StoreIcon name={(['verify', 'support', 'truck'] as const)[i]} size={32} />
              <div><h3>{item.title}</h3><p>{item.text}</p></div>
            </div>
          ))}
        </div>
      </section>

      <section className="py-12 md:py-16 bg-white">
        <div className="store-wrap text-left">
          <div className="store-sequence flex flex-col md:flex-row md:justify-between md:items-end gap-6 mb-10 md:mb-12">
            <div>
              <span className="text-xs font-bold text-[#a74921] uppercase tracking-widest">DÀNH RIÊNG CHO BẠN</span>
              <h2 className="font-noto-serif text-3xl md:text-4xl font-bold text-[#25211e]">Nhạc cụ nổi bật</h2>
            </div>
            <Link
              to="/products"
              className="font-semibold text-slate-900 border-b-2 border-slate-900 pb-1 hover:text-amber-600 hover:border-amber-600 transition-colors"
            >
              XEM TẤT CẢ NHẠC CỤ
            </Link>
          </div>

          {featuredProducts.length > 0 ? (
            <div className="store-cards grid grid-cols-2 lg:grid-cols-4 gap-4 md:gap-8">
              {featuredProducts.map((product) => (
                <ProductCard key={product.id} product={product} />
              ))}
            </div>
          ) : featuredLoading ? (
            <div className="catalog-loading home-loading" role="status" aria-label="Đang tải nhạc cụ">
              {Array.from({ length: 4 }).map((_, index) => (
                <div key={index} className="rounded-2xl" />
              ))}
            </div>
          ) : (
            <p className="catalog-message">Chưa có nhạc cụ nổi bật để hiển thị.<Link to="/products">Xem cửa hàng</Link></p>
          )}
        </div>
      </section>

      <div className="store-interlude" aria-hidden="true">
        <Suspense fallback={null}><GuitarStrings /></Suspense>
        <svg viewBox="0 0 40 40" width="40" height="40" fill="none">
          <path d="M3 17v8m6-15v20m6-26v32m6-23v14m6-20v25m6-18v12m5-8v4"
            stroke="currentColor" strokeWidth="3.6" strokeLinecap="round" />
        </svg>
      </div>

      <section className="py-16 md:py-20 overflow-hidden bg-white">
        <div className="container mx-auto px-4 sm:px-6 lg:px-16">
          <div className="grid grid-cols-1 lg:grid-cols-2 gap-12 lg:gap-20 items-center">
            <div className="store-photo relative h-[420px] md:h-[520px] lg:h-[600px]">
              <img onError={event => { event.currentTarget.hidden = true; }}
                alt="Bộ sưu tập nhạc cụ được trưng bày trong cửa hàng"
                className="w-full h-full object-cover shadow-2xl"
                src="https://images.unsplash.com/photo-1525201548942-d8732f6617a0?auto=format&fit=crop&w=1400&q=85"
              />
              <div className="store-reveal absolute -bottom-6 md:-bottom-10 right-4 left-4 sm:left-auto md:-right-10 bg-white p-6 md:p-12 max-w-xs border border-slate-200 shadow-lg">
                <p className="text-2xl italic text-slate-900 leading-tight mb-4">
                  "Một nhạc cụ phù hợp giúp việc luyện tập và biểu diễn trở nên tự nhiên hơn."
                </p>
                <p className="text-xs text-amber-700 mt-4 uppercase font-semibold">DUY NGUYỄN</p>
              </div>
            </div>

            <div className="store-sequence space-y-6 md:space-y-8 lg:pl-12">
              <span className="text-xs font-bold text-amber-600 uppercase tracking-[0.2em]">CỬA HÀNG CỦA CHÚNG TÔI</span>
              <h2 className="text-3xl md:text-5xl font-bold text-slate-900">
                Không gian chọn mua <br /> nhạc cụ đáng tin cậy
              </h2>
              <div className="w-16 h-1 bg-slate-900" />
              <p className="text-base md:text-lg text-slate-700 leading-relaxed">
                Chúng tôi tập trung vào những sản phẩm có thông tin rõ ràng, hình ảnh thực tế và mức giá dễ so sánh để bạn chọn được nhạc cụ phù hợp.
              </p>
              <p className="text-base text-slate-700 leading-relaxed">
                Dù bạn mới bắt đầu học đàn hay đang tìm một nhạc cụ để biểu diễn, cửa hàng luôn ưu tiên trải nghiệm mua sắm rõ ràng, dễ tra cứu và thuận tiện.
              </p>
              <Link to="/products" className="flex items-center gap-4 group hover:gap-6 transition-all">
                <span className="w-12 h-[1.5px] bg-slate-900 group-hover:w-20 transition-all" />
                <span className="font-semibold text-slate-900 uppercase tracking-widest text-sm">KHÁM PHÁ SẢN PHẨM</span>
              </Link>
            </div>
          </div>
        </div>
      </section>

      {teachers.length > 0 && <section className="faculty" aria-labelledby="faculty-heading">
        <div className="store-wrap">
          <div className="faculty-head store-reveal">
            <div><span>Duy Nguyễn</span><h2 id="faculty-heading">Đội ngũ giảng viên</h2></div>
            <Link to="/courses">Khám phá khóa học <span aria-hidden="true">↗</span></Link>
          </div>
          <div className="faculty-grid">
            {teachers.map(t=><article key={t.id} className="store-reveal">
              <div className="faculty-portrait" aria-hidden="true">
                {t.name.split(' ').slice(-2).map(part=>part[0]).join('').toUpperCase()}
                {t.photo && <img src={t.photo} alt="" loading="lazy" referrerPolicy="no-referrer"
                  onError={event=>{event.currentTarget.hidden=true;}}/>}
              </div>
              <div className="faculty-info">
                <span>{t.specialty}</span>
                <h3>{t.name}</h3>
                {t.experience>0 && <p>{t.experience} năm kinh nghiệm</p>}
                {(t.bio || t.credentials) && <details>
                  <summary>Xem hồ sơ</summary>
                  {t.bio && <p>{t.bio}</p>}
                  {t.credentials && <p><b>Bằng cấp và thành tích</b><br/>{t.credentials}</p>}
                </details>}
              </div>
            </article>)}
          </div>
        </div>
      </section>}

      <section className="home-contact py-16 md:py-20 border-y">
        <div className="store-sequence container mx-auto px-4 sm:px-6 lg:px-16 text-center max-w-4xl">
          <StoreIcon name="auto_awesome" size="1em" className="inline-block shrink-0 text-4xl text-amber-600 mb-6" />
          <h2 className="text-3xl md:text-4xl font-bold text-slate-900 mb-6">Nhận thông tin sản phẩm mới</h2>
          <p className="text-base md:text-lg text-slate-700 mb-8 leading-relaxed">
            Theo dõi các mẫu nhạc cụ mới, chương trình ưu đãi và gợi ý chọn sản phẩm từ cửa hàng.
          </p>
          <form className="flex flex-col sm:flex-row max-w-2xl mx-auto gap-4">
            <input
              type="email"
              placeholder="Địa chỉ email của bạn"
              className="min-w-0 flex-1 bg-white border-b-2 border-slate-900 focus:ring-0 focus:border-amber-600 px-6 py-4 font-base rounded-none"
            />
            <button className="px-10 py-4 bg-slate-900 text-white font-semibold hover:bg-slate-800 transition-colors">
              ĐĂNG KÝ
            </button>
          </form>
        </div>
      </section>
    </div>
  );
};
