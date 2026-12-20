import { useEffect, useState, type FormEvent } from 'react';
import type { Order } from '../services/orders';
import { cancelLink, dateTime, getPending, getRequests, labels, money, submitRequest,
  type Cancellation, type PendingLink } from '../services/cancellations';

const field = 'w-full rounded-lg border border-slate-300 p-3 text-sm';
const button = 'rounded-lg bg-slate-900 px-5 py-3 text-sm font-semibold text-white disabled:opacity-50';

export function CancellationPanel({ order }: { order: Order }) {
  const [items, setItems] = useState<Cancellation[] | null>(null);
  const [open, setOpen] = useState(false);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  useEffect(() => {
    let live = true;
    getRequests(order.id).then(data => { if (live) setItems(data); })
      .catch(e => { if (live) setError(e.message); });
    return () => { live = false; };
  }, [order.id]);
  const paid = order.paymentStatus === 'PAID';
  const eligible = order.status === 'preparing' && (paid || (order.paymentStatus === 'PENDING' && order.paymentMethod === 'COD'));
  const canRequest = eligible && items && !items.some(item => item.status === 'REQUESTED');
  async function send(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const data = new FormData(event.currentTarget);
    const value = (name: string) => String(data.get(name) ?? '').trim();
    setBusy(true);
    setError('');
    try {
      const item = await submitRequest(order.id, value('reason'), value('note'), paid ? {
        bankName: value('bankName'), accountNumber: value('accountNumber'), holder: value('holder'),
      } : undefined);
      setItems(previous => [item, ...(previous ?? [])]);
      setOpen(false);
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Không gửi được yêu cầu.');
    } finally { setBusy(false); }
  }
  return <section className="mb-6 space-y-4 rounded-2xl border border-slate-200 bg-white p-5 text-sm text-slate-700">
    <h2 className="font-bold text-slate-900">Hủy đơn và hoàn tiền</h2>
    {items?.map(item => <div key={item.id} className="rounded-xl bg-slate-50 p-4">
      <strong>{labels[item.status]}</strong> · {dateTime(item.requestedAt)}
      <p className="mt-1 break-words">{item.reason}</p>
      {item.status === 'REQUESTED' && <p>Cửa hàng sẽ kiểm tra yêu cầu trước khi giao hàng.</p>}
      {item.rejectionReason && <p>Lý do từ chối: {item.rejectionReason}</p>}
      {item.status === 'REFUND_PENDING' && <p>Cửa hàng đang xử lý chuyển khoản {money(item.amount)}.</p>}
      {item.refundRef && <p>Mã giao dịch: {item.refundRef} · {item.refundedAt && dateTime(item.refundedAt)}</p>}
    </div>)}
    {order.status === 'shipping' && <p>Đơn đang vận chuyển. Vui lòng liên hệ cửa hàng nếu cần hỗ trợ.</p>}
    {order.status === 'delivered' && <p>Đơn đã giao. Vui lòng liên hệ cửa hàng để được hỗ trợ đổi trả.</p>}
    {order.paymentStatus === 'REVIEW_REQUIRED' && <p>Cửa hàng cần đối soát thanh toán trước khi xử lý hủy đơn.</p>}
    {order.status === 'pending_payment' && <p>Kiểm tra phiên PayOS trong lịch sử mua hàng trước khi hủy.</p>}
    {order.status === 'cancelled' && items?.length === 0 && <p>Đơn hàng đã hủy.</p>}
    {canRequest && !open && <button className="font-bold text-rose-700 underline" onClick={() => setOpen(true)}>Yêu cầu hủy đơn</button>}
    {canRequest && open && <form onSubmit={send} className="space-y-4">
      <p>Đơn <strong>#{order.orderCode}</strong> · {money(order.total)}</p>
      <label className="block">Lý do hủy
        <select name="reason" className={field} required defaultValue="">
          <option value="" disabled>Chọn lý do</option>
          {['Thay đổi quyết định mua hàng','Đặt nhầm sản phẩm','Muốn thay đổi thông tin giao hàng','Thời gian giao hàng không phù hợp','Lý do khác'].map(r => <option key={r}>{r}</option>)}
        </select>
      </label>
      <label className="block">Ghi chú (không bắt buộc)<textarea name="note" rows={2} maxLength={1000} className={field} /></label>
      {paid && <fieldset className="grid gap-3 md:grid-cols-3">
        <legend className="mb-2 font-semibold">Tài khoản nhận hoàn tiền</legend>
        <label>Ngân hàng<input name="bankName" required maxLength={100} className={field}/></label>
        <label>Số tài khoản<input name="accountNumber" inputMode="numeric" pattern="[0-9]{4,30}" required autoComplete="off" className={field}/></label>
        <label>Chủ tài khoản<input name="holder" required maxLength={120} className={field}/></label>
        <p className="md:col-span-3">Chỉ nhập thông tin tài khoản nhận tiền. Không nhập số thẻ, mật khẩu hay OTP.</p>
      </fieldset>}
      <button className={button} disabled={busy}>{busy ? 'Đang gửi…' : 'Gửi yêu cầu'}</button>
      <button type="button" disabled={busy} onClick={() => setOpen(false)} className="ml-5">Quay lại</button>
    </form>}
    {error && <p role="alert" className="text-rose-700">{error}</p>}
  </section>;
}

export function PendingPayments() {
  const [links, setLinks] = useState<PendingLink[]>([]);
  const [busy, setBusy] = useState<number>();
  const [message, setMessage] = useState('');
  useEffect(() => {
    let live = true;
    getPending().then(rows => { if (live) setLinks(rows); })
      .catch(() => { if (live) setMessage('Chưa tải được phiên PayOS đang chờ. Vui lòng tải lại trang.'); });
    return () => { live = false; };
  }, []);
  async function cancel(code: number) {
    if (!window.confirm('Kiểm tra PayOS và hủy phiên này nếu chưa thanh toán?')) return;
    setBusy(code);
    try {
      const result = await cancelLink(code);
      if (result.success) { window.location.assign('/orders/' + result.orderId); return; }
      if (result.status === 'CANCELLED') {
        setLinks(rows => rows.filter(row => row.payosOrderCode !== code));
        setMessage('Đã hủy phiên chưa thanh toán và giải phóng hàng đang giữ.');
      } else setMessage('Chưa xác minh được giao dịch. Nếu đã chuyển tiền, hãy liên hệ cửa hàng.');
    } catch { setMessage('Chưa thể hủy phiên. Vui lòng kiểm tra lại trước khi thanh toán.'); }
    finally { setBusy(undefined); }
  }
  if (!links.length && !message) return null;
  return <section className="mb-6 rounded-2xl border border-amber-200 bg-amber-50 p-5 text-sm">
    {!!links.length && <h2 className="font-bold">Phiên PayOS chờ thanh toán</h2>}
    {links.map(link => <div key={link.payosOrderCode} className="mt-3 flex flex-wrap items-center gap-4">
      <span className="mr-auto">#{link.payosOrderCode} · {money(link.total)} · Giữ đến {dateTime(link.expiresAt)}</span>
      {link.checkoutUrl?.startsWith('https://') && <a className="underline" href={link.checkoutUrl}>Tiếp tục thanh toán</a>}
      <button className="font-semibold text-rose-700" disabled={busy != null} onClick={() => cancel(link.payosOrderCode)}>
        {busy === link.payosOrderCode ? 'Đang kiểm tra…' : 'Hủy phiên'}
      </button>
    </div>)}
    {message && <p role="status">{message}</p>}
  </section>;
}
