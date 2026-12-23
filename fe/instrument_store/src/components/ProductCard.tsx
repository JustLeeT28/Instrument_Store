import { productImageProps } from './productImage';
import { StoreIcon } from './StoreIcon';
import { useState } from 'react';
import { Link } from 'react-router-dom';
import { addCartItem } from '../services/cart';
import { CartNotification } from './CartNotification';

export interface Product {
  id: string;
  slug?: string;
  name: string;
  brand: string;
  price: number;
  image: string;
  images?: string[];
  rating?: number;
  badge?: string;
}

interface ProductCardProps {
  product: Product;
}

export const ProductCard: React.FC<ProductCardProps> = ({ product }) => {
  const [addingToCart, setAddingToCart] = useState(false);
  const [showNotification, setShowNotification] = useState(false);
  const [notificationMessage, setNotificationMessage] = useState('');

  const handleAddToCart = async () => {
    if (addingToCart) return;

    try {
      setAddingToCart(true);
      setNotificationMessage('');
      await addCartItem(product.id, 1);
      setNotificationMessage('Đã thêm vào giỏ hàng');
      setShowNotification(true);
    } catch (error) {
      setNotificationMessage(error instanceof Error ? error.message : 'Không thêm được vào giỏ hàng');
      setShowNotification(true);
    } finally {
      setAddingToCart(false);
    }
  };

  return (
    <div className="product-tile group min-w-0 text-left">
      <div className="product-frame relative aspect-[3/4] rounded-xl bg-stone-100 mb-4 overflow-hidden border border-transparent group-hover:border-slate-300 transition-all">
        <img
          alt={product.name}
          className="w-full h-full object-contain p-4 transition-transform duration-700 group-hover:scale-105"
          {...productImageProps(product.image, 'card')}
        />
        {product.badge && (
          <div className="absolute top-4 left-4 bg-white px-3 py-1 text-xs font-semibold uppercase">
            {product.badge}
          </div>
        )}
        <Link
          to={`/product/${product.slug ?? product.id}`}
          aria-label={product.name}
          className="absolute inset-0 flex items-end focus-visible:outline-offset-[-3px]"
        >
          <span className="hidden w-full translate-y-full bg-black/85 py-3 text-center text-sm font-semibold text-white transition-transform group-hover:translate-y-0 lg:block">Xem chi tiết</span>
        </Link>
      </div>
      <p className="tile-brand">{product.brand}</p>
      <Link to={`/product/${product.slug ?? product.id}`} className="hover:underline">
        <h4 className="break-words text-sm sm:text-base font-semibold text-slate-900 mb-1">{product.name}</h4>
      </Link>
      <div className="flex flex-wrap items-center justify-between gap-1">
        {product.price > 0 && <p className="text-sm sm:text-base font-bold text-[#a74921]">{product.price.toLocaleString('vi-VN')} đ</p>}
        {!!product.rating && (
          <div className="flex items-center gap-1">
            <StoreIcon name="star" size="1em" className="inline-block shrink-0 text-sm" />
            <span className="text-xs text-slate-600">{product.rating}</span>
          </div>
        )}
      </div>
      <button
        type="button"
        onClick={handleAddToCart}
        disabled={addingToCart}
        className="tile-buy mt-4 inline-flex items-center justify-center gap-2 rounded-full border border-slate-900 px-1 sm:px-4 min-h-11 py-2 sm:py-3 text-sm font-semibold text-slate-900 transition-all hover:bg-slate-900 hover:text-white disabled:cursor-not-allowed disabled:opacity-60"
      >
        <StoreIcon name="bag" size={17} />
        {addingToCart ? 'Đang thêm…' : 'Thêm vào giỏ'}
      </button>
      <CartNotification
        message={notificationMessage}
        visible={showNotification}
        onClose={() => setShowNotification(false)}
      />
    </div>
  );
};
