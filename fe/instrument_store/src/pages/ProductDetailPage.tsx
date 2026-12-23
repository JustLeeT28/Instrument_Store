import { StoreIcon } from '../components/StoreIcon';
import { useEffect, useRef, useState } from 'react';
import { Link, useParams, useNavigate } from 'react-router-dom';
import { API_BASE } from '../services/api';
import type { ProductItem } from '../services/products';
import { isAuthenticated } from '../services/auth';
import { addFavorite, fetchFavoriteStatus, removeFavorite } from '../services/favorites';
import { addCartItem } from '../services/cart';
import { CartNotification } from '../components/CartNotification';

import { PLACEHOLDER_IMAGE, productImageProps } from '../components/productImage';

import './ProductDetailPage.css';

const specLabels: Record<string, string> = {
  top: 'Mặt đàn', size: 'Kích thước', bridge: 'Ngựa đàn', finish: 'Lớp hoàn thiện',
  strings: 'Dây đàn', back_side: 'Lưng và hông', body_shape: 'Dáng đàn',
  fingerboard: 'Mặt phím', neck_material: 'Cần đàn', tuning_machines: 'Khóa đàn',
};

const formatPrice = (value: number) => value.toLocaleString('vi-VN') + ' ₫';

export const ProductDetailPage = () => {
  const preview = useRef<HTMLDialogElement>(null);
  const [zoomed, setZoomed] = useState(false);
  const [quantity, setQuantity] = useState(1);
  const { slug } = useParams();
  const navigate = useNavigate();
  const [product, setProduct] = useState<ProductItem | null>(null);
  const [selectedImage, setSelectedImage] = useState(PLACEHOLDER_IMAGE);
  const [loading, setLoading] = useState(true);
  const [isFavorite, setIsFavorite] = useState(false);
  const [favoriteLoading, setFavoriteLoading] = useState(false);
  const [favoriteError, setFavoriteError] = useState<string | null>(null);
  const [cartLoading, setCartLoading] = useState(false);
  const [showNotification, setShowNotification] = useState(false);
  const [notificationMessage, setNotificationMessage] = useState('');

  useEffect(() => {
    let mounted = true;
    const load = async () => {
      if (!slug) return;
      try {
        setLoading(true);
        setQuantity(1);
        setIsFavorite(false);
        setFavoriteLoading(false);
        setFavoriteError(null);
        setProduct(null);
        const resp = await fetch(`${API_BASE}/products/slug/${encodeURIComponent(slug)}`);
        if (!resp.ok) throw new Error('Product not found');
        const data = await resp.json();
        const images = Array.isArray(data.images) && data.images.length > 0
          ? data.images
          : [data.image || PLACEHOLDER_IMAGE];
        if (mounted) {
          setProduct({ ...data, image: data.image ?? images[0], images });
          setSelectedImage(data.image || images[0]);
          setLoading(false);
        }

        if (mounted && isAuthenticated()) {
          try {
            setFavoriteLoading(true);
            const favorite = await fetchFavoriteStatus(data.id);
            if (mounted) setIsFavorite(favorite);
          } catch (favoriteStatusError) {
            console.error('Failed to load favorite status', favoriteStatusError);
          } finally {
            if (mounted) setFavoriteLoading(false);
          }
        }
      } catch (e) {
        console.error('Failed to load product', e);
      } finally {
        if (mounted) setLoading(false);
      }
    };
    load();
    return () => { mounted = false; };
  }, [slug]);

  const handleFavoriteClick = async () => {
    if (!isAuthenticated()) {
      navigate('/login');
      return;
    }

    if (!product?.id || favoriteLoading) return;

    const nextFavorite = !isFavorite;
    setIsFavorite(nextFavorite);
    setFavoriteLoading(true);
    setFavoriteError(null);

    try {
      if (nextFavorite) {
        await addFavorite(product.id);
      } else {
        await removeFavorite(product.id);
      }
    } catch (err) {
      setIsFavorite(!nextFavorite);
      setFavoriteError(err instanceof Error ? err.message : 'Không cập nhật được danh sách yêu thích');
    } finally {
      setFavoriteLoading(false);
    }
  };

   const handleAddToCart = async () => {
     if (!product?.id || cartLoading) return;

     try {
       setCartLoading(true);
       setNotificationMessage('');
       await addCartItem(product.id, quantity);
       setNotificationMessage('Đã thêm vào giỏ hàng');
       setShowNotification(true);
     } catch (err) {
       setNotificationMessage(err instanceof Error ? err.message : 'Không thêm được vào giỏ hàng');
       setShowNotification(true);
     } finally {
       setCartLoading(false);
     }
   };

  if (loading) return <div className="p-8">Đang tải...</div>;
  if (!product) return <div className="p-8">Sản phẩm không tồn tại.</div>;
  const available = product.availableQty ?? product.stockQty;

  const soldOut = available != null && available <= 0;
  const images = [...new Set([product.image, ...(product.images ?? [])].filter((url): url is string => !!url))];
  const specs = (Array.isArray(product.specs)
    ? product.specs
    : Object.entries(product.specs ?? {}).map(([key, value]) => ({ key, value: String(value) })))
    .filter(spec => spec.key && spec.value);
  const categoryLink = product.category ? '/products?category=' + encodeURIComponent(product.category) : '/products';

  return (
    <main className="product-detail">
      <nav className="detail-crumbs" aria-label="Đường dẫn">
        <Link to="/products">Cửa hàng</Link>
        {product.category && <>
          <StoreIcon name="chevron_right" size={14} />
          <Link to={categoryLink}>{product.category}</Link>
        </>}
        <StoreIcon name="chevron_right" size={14} />
        <span aria-current="page">{product.name}</span>
      </nav>

      <div className="detail-overview">
        <div className="detail-gallery">
          <button type="button" className="detail-photo" aria-label="Phóng to ảnh sản phẩm"
            onClick={() => preview.current?.showModal()}>
            <img {...productImageProps(selectedImage, 'detail')} alt={product.name} />
            <span><StoreIcon name="expand" size={18} /></span>
          </button>
          {images.length > 1 && <div className="detail-thumbs">
            {images.map((image, index) => (
              <button key={image} type="button" aria-pressed={selectedImage === image}
                onClick={() => setSelectedImage(image)} aria-label={`Xem ảnh sản phẩm ${index + 1}`}>
                <img {...productImageProps(image, 'thumbnail')} alt="" />
              </button>
            ))}
          </div>}
        </div>

        <div className="detail-info">
          <div className="detail-heading">
            <div className="detail-meta">
              {product.brand && <Link to={'/products?brand=' + encodeURIComponent(product.brand)}>{product.brand}</Link>}
              {product.badge && <strong>{product.badge}</strong>}
              {available != null && <span className={soldOut ? 'sold-out' : 'in-stock'}>
                {soldOut ? 'Hết hàng' : 'Còn hàng'}
              </span>}
            </div>
            <h1>{product.name}</h1>
            {Number(product.rating) > 0 && <p className="detail-rating">
              <StoreIcon name="star" size={16} /> {product.rating} / 5
              {!!product.reviewCount && <span>({product.reviewCount} đánh giá)</span>}
            </p>}
            <p className="detail-price">{formatPrice(product.price)}</p>
            {product.description && <p className="detail-description">{product.description}</p>}
          </div>
          <div className="detail-buy">
            {!soldOut && <div className="detail-count">
              <span>Số lượng</span>
              <div>
                <button type="button" aria-label="Giảm số lượng" disabled={quantity <= 1 || cartLoading}
                  onClick={() => setQuantity(quantity - 1)}><StoreIcon name="remove" size={16} /></button>
                <output aria-label="Số lượng">{quantity}</output>
                <button type="button" aria-label="Tăng số lượng" disabled={cartLoading || (available != null && quantity >= available)}
                  onClick={() => setQuantity(quantity + 1)}><StoreIcon name="add" size={16} /></button>
              </div>
              {quantity > 1 && <strong aria-live="polite">{formatPrice(product.price * quantity)}</strong>}
            </div>}
            <div className="detail-actions">
              <button type="button" onClick={handleAddToCart} disabled={cartLoading || soldOut}>
                <StoreIcon name="bag" size={20} />
                {soldOut ? 'Tạm hết hàng' : cartLoading ? 'Đang thêm…' : 'Thêm vào giỏ hàng'}
              </button>
              <button type="button" onClick={handleFavoriteClick} disabled={favoriteLoading}
                aria-pressed={isFavorite} aria-label={isFavorite ? 'Xóa khỏi danh sách yêu thích' : 'Thêm vào danh sách yêu thích'}>
                <StoreIcon name="heart" size={22} filled={isFavorite} />
              </button>
            </div>
            {favoriteError && <p role="alert" className="mt-2 text-red-700">{favoriteError}</p>}
          </div>
        </div>
      </div>

      {specs.length > 0 && <section className="detail-specs">
        <h2><StoreIcon name="filter" size={20} />Thông số kỹ thuật</h2>
        <dl>
          {specs.map(({ key, value }, index) => (
            <div key={key + index}>
              <dt>{specLabels[key.toLowerCase()] ?? key.replaceAll('_', ' ')}</dt>
              <dd>{value}</dd>
            </div>
          ))}
        </dl>
      </section>}

      <dialog className="detail-preview" ref={preview} aria-label={product.name} onClose={() => setZoomed(false)}
        onClick={event => { if (event.target === event.currentTarget) preview.current?.close(); }}>
        <button type="button" onClick={() => preview.current?.close()} aria-label="Đóng ảnh"><StoreIcon name="close" /></button>
        <button type="button" className="detail-zoom" aria-label={zoomed ? 'Thu nhỏ' : 'Xem chi tiết ảnh'}
          aria-pressed={zoomed} onClick={() => setZoomed(!zoomed)}>
          <img {...productImageProps(selectedImage, 'detail')} sizes={zoomed ? '1600px' : '96vw'} loading="lazy" fetchPriority="low" alt={product.name} />
        </button>
      </dialog>
      <CartNotification message={notificationMessage} visible={showNotification} onClose={() => setShowNotification(false)} />
    </main>
  );
};
