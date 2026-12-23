import { useEffect, useState } from 'react';
import { StoreIcon } from '../components/StoreIcon';
import { fetchProductCards } from '../services/products';
import { Link, useLocation, useSearchParams } from 'react-router-dom';
import { ProductCard } from '../components/ProductCard';
import { Categories } from '../components/Categories';
import { API_BASE } from '../services/api';
import type { Product } from '../components/ProductCard';

import { PLACEHOLDER_IMAGE } from '../components/productImage';

const MAX_PRICE = 300_000_000;
const filterKeys = ['brand', 'category', 'minPrice', 'maxPrice'];

type Brand = {
  id: string;
  name?: string;
  band?: string;
  slug?: string;
};

export const ProductsPage = () => {
  const [searchParams, setSearchParams] = useSearchParams();
  const [filtersOpen, setFiltersOpen] = useState(false);
  const location = useLocation();
  const filters = {
    brands: searchParams.getAll('brand'),
    categories: searchParams.getAll('category'),
    minPrice: Number(searchParams.get('minPrice') ?? 0),
    maxPrice: Number(searchParams.get('maxPrice') ?? MAX_PRICE),
  };
  const invalidPrice = filters.minPrice > filters.maxPrice;
  const hasFilters = filterKeys.some(key => searchParams.has(key));
  const [brands, setBrands] = useState<Brand[]>([]);
  const [brandLoading, setBrandLoading] = useState(true);
  const [result, setResult] = useState<{ query: string; products: Product[]; error?: boolean }>();
  const products = result?.products ?? [];
  const query = searchParams.toString();
  const loading = !invalidPrice && result?.query !== query;
  const editingPrice = location.state?.catalogFilter === 'price';

  function updateFilter(key: string, values: string[]) {
    const next = new URLSearchParams(searchParams);
    next.delete(key);
    values.forEach(value => next.append(key, value));
    const price = key === 'minPrice' || key === 'maxPrice';
    setSearchParams(next, { replace: price, state: { catalogFilter: price ? 'price' : 'option' } });
  }

  function clearFilters() {
    const next = new URLSearchParams(searchParams);
    filterKeys.forEach(key => next.delete(key));
    setSearchParams(next, { state: { catalogFilter: 'reset' } });
  }

  useEffect(() => {
    if (invalidPrice) return;
    const controller = new AbortController();
    const { signal } = controller;
    async function loadProducts() {
      try {
        const data = await fetchProductCards(new URLSearchParams(query), undefined, signal);
        if (signal.aborted) return;
        setResult({
          query,
          products: data.map(p => ({
            id: p.id,
            slug: p.slug,
            name: p.name,
            brand: p.brand ?? p.category ?? 'Unknown',
            price: p.price ?? 0,
            image: p.image || p.images?.[0] || PLACEHOLDER_IMAGE,
            rating: p.rating ?? undefined,
            badge: p.badge ?? undefined,
          })),
        });
      } catch (error) {
        if (signal.aborted) return;
        setResult({ query, products: [], error: true });
        console.error('Product fetch error:', error);
      }
    }
    const timer = window.setTimeout(loadProducts, editingPrice ? 300 : 0);
    return () => {
      window.clearTimeout(timer);
      controller.abort();
    };
  }, [query, editingPrice, invalidPrice]);

  useEffect(() => {
    let isMounted = true;

    const loadBrands = async () => {
      try {
        const response = await fetch(`${API_BASE}/brands`);
        if (!response.ok) {
          throw new Error('Failed to load brands');
        }
        const data: Brand[] = await response.json();
        if (isMounted) {
          setBrands(data);
        }
      } catch (error) {
        console.error('Brand fetch error:', error);
      } finally {
        if (isMounted) {
          setBrandLoading(false);
        }
      }
    };

    loadBrands();

    return () => { isMounted = false; };
  }, []);

  const productBrands = Array.from(new Set([...filters.brands, ...products.map(p => p.brand)]));

  const brandOptions =
    brands.length > 0
      ? brands.map((brand) => brand.name ?? brand.band ?? brand.slug ?? '')
      : productBrands;

  return (
    <div className="min-h-screen">
      <header className="page-banner">
        <div className="store-wrap">
          <Link to="/">Trang chủ</Link><span aria-hidden="true"> / </span>Cửa hàng
          <h1>Khám phá nhạc cụ</h1>
        </div>
      </header>
      <main className="max-w-screen-2xl mx-auto px-4 sm:px-6 lg:px-16 py-5 sm:py-8 lg:py-12">
        <div className="flex flex-col lg:flex-row gap-4 lg:gap-8">
          {/* Sidebar Filters */}
          <aside className="catalog-filters w-full lg:w-72 flex-shrink-0">
            <button className="flex min-h-12 w-full items-center justify-between rounded-xl border border-stone-300 px-4 font-semibold lg:hidden"
              aria-expanded={filtersOpen} aria-controls="shop-filters" onClick={() => setFiltersOpen(!filtersOpen)}>
              <span className="flex items-center gap-2"><StoreIcon name="filter" size={19} />Bộ lọc sản phẩm</span>
              <StoreIcon name={filtersOpen ? 'close' : 'down'} size={18} />
            </button>
            <div id="shop-filters" className={`mt-4 space-y-6 text-left lg:mt-0 lg:block ${filtersOpen ? 'block' : 'hidden'}`}>
              <div className="flex items-center justify-between gap-2">
                <span className="hidden items-center gap-2 font-semibold lg:flex"><StoreIcon name="filter" size={18} />Bộ lọc</span>
                <span className="text-sm lg:hidden" role="status">{invalidPrice ? 'Giá chưa hợp lệ' : loading ? 'Đang lọc…' : result?.error ? 'Lỗi tải sản phẩm' : products.length + ' sản phẩm'}</span>
                <button onClick={clearFilters} disabled={!hasFilters} className="text-sm font-semibold text-orange-800 enabled:hover:underline disabled:opacity-40">Xóa bộ lọc</button>
              </div>
              {/* Categories */}
              <div>
                <Categories
                  selected={filters.categories}
                  onChange={cats => updateFilter('category', cats)}
                />
              </div>

              {/* Divider between categories and other filters */}
              <div className="border-t border-slate-200 my-4" />
              {/* Brand Filter */}
              <div>
                <h3 className="text-xs font-semibold text-slate-600 uppercase mb-4">Thương hiệu</h3>
                <div className="space-y-3">
                  {brandLoading ? (
                    <p className="text-sm text-slate-500">Đang tải thương hiệu...</p>
                  ) : (
                    brandOptions.map((brand) => (
                      <label key={brand} className="flex items-center gap-3 cursor-pointer group">
                        <input
                          type="checkbox"
                          checked={filters.brands.includes(brand)}
                          onChange={e => updateFilter('brand', e.target.checked
                            ? [...filters.brands, brand]
                            : filters.brands.filter(b => b !== brand))}
                          className="w-4 h-4 rounded border-slate-300 text-amber-600 focus:ring-amber-500/20"
                        />
                        <span className="text-sm text-slate-900 group-hover:text-amber-600 transition-colors">{brand}</span>
                      </label>
                    ))
                  )}
                </div>
              </div>

              {/* Price Range */}
              <div>
                <h3 className="text-xs font-semibold text-slate-600 uppercase mb-6">Khoảng giá (VNĐ)</h3>
                <div className="px-2 space-y-6">
                  {/* Dual Range Slider */}
                  <div className="relative h-6 w-full flex items-center">
                    {/* Background Track */}
                    <div className="absolute w-full h-2 bg-slate-200 rounded-full" />
                    <div 
                      className="absolute h-2 bg-amber-600 rounded-full"
                      style={{
                        left: `${(filters.minPrice / MAX_PRICE) * 100}%`,
                        right: `${100 - (filters.maxPrice / MAX_PRICE) * 100}%`
                      }}
                    />
                    <input
                      type="range"
                      min="0"
                      max={MAX_PRICE}
                      step="1000000"
                      aria-label="Thanh giá tối thiểu"
                      value={filters.minPrice}
                      onChange={(e) => {
                        const val = Math.min(Number(e.target.value), filters.maxPrice);
                        updateFilter('minPrice', val === 0 ? [] : [String(val)]);
                      }}
                      className="absolute w-full h-6 bg-transparent appearance-none pointer-events-none cursor-pointer m-0 top-0 [&::-webkit-slider-thumb]:pointer-events-auto [&::-webkit-slider-thumb]:appearance-none [&::-webkit-slider-thumb]:w-5 [&::-webkit-slider-thumb]:h-5 [&::-webkit-slider-thumb]:rounded-full [&::-webkit-slider-thumb]:bg-amber-600 [&::-webkit-slider-thumb]:border-2 [&::-webkit-slider-thumb]:border-white [&::-webkit-slider-thumb]:shadow-md [&::-webkit-slider-runnable-track]:bg-transparent [&::-moz-range-track]:bg-transparent [&::-moz-range-thumb]:pointer-events-auto"
                    />
                    <input
                      type="range"
                      min="0"
                      max={MAX_PRICE}
                      step="1000000"
                      aria-label="Thanh giá tối đa"
                      value={filters.maxPrice}
                      onChange={(e) => {
                        const val = Math.max(Number(e.target.value), filters.minPrice);
                        updateFilter('maxPrice', val === MAX_PRICE ? [] : [String(val)]);
                      }}
                      className="absolute w-full h-6 bg-transparent appearance-none pointer-events-none cursor-pointer m-0 top-0 [&::-webkit-slider-thumb]:pointer-events-auto [&::-webkit-slider-thumb]:appearance-none [&::-webkit-slider-thumb]:w-5 [&::-webkit-slider-thumb]:h-5 [&::-webkit-slider-thumb]:rounded-full [&::-webkit-slider-thumb]:bg-amber-600 [&::-webkit-slider-thumb]:border-2 [&::-webkit-slider-thumb]:border-white [&::-webkit-slider-thumb]:shadow-md [&::-webkit-slider-runnable-track]:bg-transparent [&::-moz-range-track]:bg-transparent [&::-moz-range-thumb]:pointer-events-auto"
                    />
                  </div>

                  {/* Price Inputs */}
                  <div className="grid grid-cols-2 gap-4">
                    <div className="space-y-1">
                      <label className="text-[10px] text-slate-500 font-bold uppercase">Tối thiểu</label>
                      <div className="relative">
                        <input
                          type="text"
                          inputMode="numeric"
                          aria-label="Giá tối thiểu"
                          placeholder={(0).toLocaleString('vi-VN')}
                          value={searchParams.has('minPrice') ? filters.minPrice.toLocaleString('vi-VN') : ''}
                          onChange={(e) => {
                            const rawValue = e.target.value.replace(/\D/g, '');
                            updateFilter('minPrice', rawValue ? [String(Math.min(Number(rawValue), MAX_PRICE))] : []);
                          }}
                          className="w-full text-xs font-semibold p-2 border border-slate-200 rounded focus:ring-1 focus:ring-amber-500 outline-none"
                        />
                        <span className="absolute right-2 top-2 text-[10px] text-slate-400">₫</span>
                      </div>
                    </div>
                    <div className="space-y-1">
                      <label className="text-[10px] text-slate-500 font-bold uppercase">Tối đa</label>
                      <div className="relative">
                        <input
                          type="text"
                          inputMode="numeric"
                          aria-label="Giá tối đa"
                          placeholder={MAX_PRICE.toLocaleString('vi-VN')}
                          value={searchParams.has('maxPrice') ? filters.maxPrice.toLocaleString('vi-VN') : ''}
                          onChange={(e) => {
                            const rawValue = e.target.value.replace(/\D/g, '');
                            updateFilter('maxPrice', rawValue ? [String(Math.min(Number(rawValue), MAX_PRICE))] : []);
                          }}
                          className="w-full text-xs font-semibold p-2 border border-slate-200 rounded focus:ring-1 focus:ring-amber-500 outline-none"
                        />
                        <span className="absolute right-2 top-2 text-[10px] text-slate-400">₫</span>
                      </div>
                    </div>
                  </div>
                </div>
                {invalidPrice && <p role="alert" className="mt-2 text-sm text-red-700">Giá tối thiểu không được lớn hơn giá tối đa.</p>}
              </div>
            </div>
          </aside>

          {/* Product Grid */}
          <section className="min-w-0 flex-1">
            {(searchParams.get('search') || searchParams.get('category')) &&
              <div className="mb-4 flex flex-wrap items-center justify-between gap-2 text-left">
                <h2 className="m-0 break-words font-noto-serif text-2xl font-semibold [overflow-wrap:anywhere]">{searchParams.get('search') ? 'Tìm kiếm “' + searchParams.get('search') + '”' : searchParams.getAll('category').join(', ')}</h2>
                <Link className="text-sm font-semibold text-orange-800 underline" to="/products">Xem tất cả</Link>
              </div>}
            {/* Sort Bar */}
            <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4 mb-8 border-b border-slate-200 pb-4">
              <span role="status" className="text-sm text-slate-600">{invalidPrice ? 'Kiểm tra khoảng giá' : loading ? 'Đang lọc…' : result?.error ? 'Lỗi tải sản phẩm' : 'Hiển thị ' + products.length + ' sản phẩm'}</span>
              <div className="flex items-center justify-between gap-1 sm:gap-4">
                <label htmlFor="sort-products" className="text-sm text-slate-600 font-semibold">Sắp xếp theo:</label>
                <select id="sort-products"
                  value={searchParams.get('sort') || 'popular'}
                  onChange={e => updateFilter('sort', e.target.value === 'popular' ? [] : [e.target.value])}
                  className="min-w-0 max-w-[60%] sm:max-w-none bg-transparent border-none text-sm text-slate-900 focus:ring-0 cursor-pointer"
                >
                  <option value="popular">Mới nhất</option>
                  <option value="price-asc">Giá: Thấp đến Cao</option>
                  <option value="price-desc">Giá: Cao đến Thấp</option>
                </select>
              </div>
            </div>

            {loading && !products.length ? (
              <div className="catalog-loading" role="status" aria-label="Đang tải sản phẩm">
                {Array.from({ length: 6 }, (_, i) => <div key={i} />)}
              </div>
            ) : !loading && !invalidPrice && !products.length ? (
              <p className="catalog-message" role="status">
                {result?.error ? 'Không thể tải sản phẩm.' : 'Chưa có sản phẩm phù hợp. Hãy thử từ khóa hoặc bộ lọc khác.'}
                {result?.error ? <button onClick={() => window.location.reload()}>Thử lại</button>
                  : hasFilters ? <button onClick={clearFilters}>Xóa bộ lọc</button> : <Link to="/products">Xem tất cả</Link>}
              </p>
            ) : null}
            <div aria-busy={loading} className="grid grid-cols-2 xl:grid-cols-3 gap-x-4 gap-y-8 md:gap-8">
              {!invalidPrice && products.map((product) => (
                <ProductCard key={product.id} product={product} />
              ))}
            </div>
          </section>
        </div>
      </main>
    </div>
  );
};
