import { useEffect, useRef, useState, type FormEvent } from 'react';
import { fetchCurrentUser } from '../services/auth';
import type { CartItem } from '../services/cart';
import { checkout, previewCheckout, type Delivery, type Quote } from '../services/orders';

const money = (value: number) => value.toLocaleString('vi-VN', { style: 'currency', currency: 'VND' });
const input = 'mt-1 w-full rounded-xl border border-slate-300 bg-white px-3 py-2.5 font-normal text-slate-950 focus:outline-amber-700';
const fields = [
  ['recipient', 'Tên người nhận', 100, 'name'],
  ['phone', 'Số điện thoại', 20, 'tel'],
  ['line1', 'Số nhà, đường, thôn hoặc ấp', 255, 'address-line1'],
  ['ward', 'Phường hoặc xã', 100, 'address-level2'],
  ['city', 'Tỉnh hoặc thành phố', 100, 'address-level1'],
] as const;

export function CheckoutDialog({ items, onClose }: { items: CartItem[]; onClose: () => void }) {
  const dialog = useRef<HTMLDialogElement>(null);
  const [delivery, setDelivery] = useState<Delivery | null>(null);
  const [method, setMethod] = useState<'PAYOS' | 'COD'>('PAYOS');
  const [coupon, setCoupon] = useState('');
  const [quote, setQuote] = useState<Quote | null>(null);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const [loading, setLoading] = useState(true);
  const ids = items.map(item => item.product.id);

  useEffect(() => {
    const modal = dialog.current!;
    modal.showModal();
    let active = true;
    fetchCurrentUser().then(user => {
      if (active) setDelivery({
        recipient: user.fullName ?? '', phone: user.phone ?? '',
        line1: user.defaultAddress?.line1 ?? '', ward: user.defaultAddress?.ward ?? '',
        city: user.defaultAddress?.city ?? '',
      });
    }).catch(() => {
      if (active) setDelivery({ recipient: '', phone: '', line1: '', ward: '', city: '' });
    });
    return () => { active = false; modal.close(); };
  }, []);

  useEffect(() => {
    let active = true;
    const timer = setTimeout(async () => {
      try {
        const result = await previewCheckout(items.map(item => item.product.id), coupon.trim());
        if (active) setQuote(result);
      } catch (err) {
        if (active) setError(err instanceof Error ? err.message : 'Không thể tính tổng tiền');
      } finally {
        if (active) setLoading(false);
      }
    }, coupon ? 450 : 0);
    return () => { active = false; clearTimeout(timer); };
  }, [items, coupon]);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (busy || !quote || !delivery || loading) return;
    const phone = delivery.phone.replace(/[\s.-]/g, '');
    if (!/^(0|\+84)[35789]\d{8}$/.test(phone)) {
      setError('Vui lòng nhập số di động Việt Nam hợp lệ.');
      return;
    }
    setBusy(true);
    setError('');
    try {
      const result = await checkout({
        productIds: ids, paymentMethod: method, couponCode: coupon.trim(), expectedTotal: quote.total,
        delivery: { recipient: delivery.recipient.trim(), phone, line1: delivery.line1.trim(),
          ward: delivery.ward.trim(), city: delivery.city.trim(), note: delivery.note?.trim() || null },
      });
      if (method === 'COD' && result.orderId) window.location.assign('/orders/' + result.orderId);
      else if (method === 'PAYOS' && result.checkoutUrl) window.location.assign(result.checkoutUrl);
      else throw new Error('Chưa nhận được kết quả. Hãy kiểm tra lịch sử đơn hàng trước khi thử lại.');
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Không thể đặt hàng');
      setBusy(false);
    }
  }

  return (
    <dialog ref={dialog} aria-labelledby="checkout-title" onCancel={event => {
      event.preventDefault();
      if (!busy) onClose();
    }} className="m-auto max-h-[92dvh] w-[94vw] max-w-2xl rounded-3xl bg-white text-slate-900 shadow-xl backdrop:bg-slate-950/55">
      <form onSubmit={submit}>
        <header className="flex items-center justify-between border-b border-slate-100 px-6 py-4">
          <h2 id="checkout-title" className="font-serif text-2xl font-semibold">Xác nhận đơn hàng</h2>
          <button type="button" disabled={busy} onClick={onClose} className="text-sm font-semibold text-amber-800">Về giỏ hàng</button>
        </header>
        <fieldset disabled={busy} className="space-y-5 p-6 text-sm">
          <div>
            <h3 className="font-bold">Người nhận</h3>
            <p className="mt-1 text-slate-500">Thay đổi ở đây chỉ áp dụng cho đơn này.</p>
          </div>
          {delivery ? <div className="grid gap-3 sm:grid-cols-2">
            {fields.map(([key, label, max, autocomplete]) => (
              <label key={key} className={key === 'line1' ? 'sm:col-span-2' : ''}>{label}
                <input required pattern=".*\S.*" maxLength={max} autoComplete={autocomplete}
                  className={input} type={key === 'phone' ? 'tel' : 'text'} value={delivery[key]}
                  onChange={e => setDelivery({ ...delivery, [key]: e.target.value })} />
              </label>
            ))}
            <label className="sm:col-span-2">Ghi chú giao hàng (không bắt buộc)
              <input className={input} maxLength={300} value={delivery.note ?? ''}
                onChange={e => setDelivery({ ...delivery, note: e.target.value })} />
            </label>
          </div> : <p>Đang tải địa chỉ…</p>}
          <fieldset className="grid gap-2 sm:grid-cols-2">
            <legend className="mb-2 font-bold">Thanh toán</legend>
            {(['PAYOS', 'COD'] as const).map(value => (
              <label key={value} className={'cursor-pointer rounded-xl border p-3 ' + (method === value ? 'border-amber-700 bg-amber-50' : 'border-slate-200')}>
                <input type="radio" className="mr-2 accent-amber-800" name="method" checked={method === value} onChange={() => setMethod(value)} />
                {value === 'COD' ? 'Trả khi nhận hàng (COD)' : 'Chuyển khoản qua PayOS'}
              </label>
            ))}
          </fieldset>
          <p className="text-slate-600">{method === 'COD' ? 'Thanh toán đủ cho người giao hàng khi nhận đơn.' : 'Sản phẩm và voucher được giữ 15 phút sau khi tạo link PayOS.'}</p>
          <div className="space-y-2 rounded-2xl bg-slate-50 p-4">
            {items.map(item => <div key={item.product.id} className="flex justify-between gap-3">
              <span>{item.product.name} × {item.quantity}</span><span>{money(item.lineTotal)}</span>
            </div>)}
            <label className="block pt-2">Mã giảm giá
              <input className={input} value={coupon} maxLength={64} placeholder="Tự áp dụng khi nhập mã" onChange={e => {
                setCoupon(e.target.value);
                setLoading(true);
                setQuote(null);
                setError('');
              }} />
            </label>
            {loading && <p role="status">Đang tính tổng tiền…</p>}
            {quote && <>
              <div className="flex justify-between">Tạm tính <span>{money(quote.subtotal)}</span></div>
              <div className="flex justify-between">Vận chuyển <span>{quote.shippingFee ? money(quote.shippingFee) : 'Miễn phí'}</span></div>
              <div className="flex justify-between text-green-700">Giảm giá <span>−{money(quote.discountAmount)}</span></div>
              <div className="flex justify-between border-t border-slate-200 pt-3 text-lg font-bold">Tổng cộng <span>{money(quote.total)}</span></div>
            </>}
          </div>
          {error && <p role="alert" className="text-red-700">{error}</p>}
          <button type="submit" disabled={!delivery || !quote || busy || loading}
            className="w-full rounded-full bg-slate-950 py-4 font-bold text-white disabled:opacity-50">
            {busy ? 'Đang xử lý…' : method === 'COD' ? 'Đặt hàng COD' : 'Tiếp tục với PayOS'}
          </button>
        </fieldset>
      </form>
    </dialog>
  );
}
