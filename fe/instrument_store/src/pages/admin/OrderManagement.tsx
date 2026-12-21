import { DeliverySummary } from '../../components/DeliverySummary';
import { useEffect, useRef, useState } from 'react';
import {
  fetchAdminOrders,
  updateAdminOrderStatus,
  type AdminOrder,
  type AdminOrderListResponse,
  type AdminOrderStatusInput,
} from '../../services/adminOrders';
import { PAYMENT_LABELS, type OrderStatus } from '../../services/orders';

const STATUS_OPTIONS: Array<{ value: OrderStatus; label: string }> = [
  { value: 'pending_payment', label: 'Chờ thanh toán' },
  { value: 'preparing', label: 'Chuẩn bị hàng' },
  { value: 'shipping', label: 'Đang vận chuyển' },
  { value: 'delivered', label: 'Đã giao hàng' },
  { value: 'cancelled', label: 'Bị huỷ' },
];

const STATUS_BADGE: Record<OrderStatus, string> = {
  pending_payment: 'bg-slate-100 text-slate-700',
  preparing: 'bg-amber-50 text-amber-700',
  shipping: 'bg-indigo-50 text-indigo-700',
  delivered: 'bg-emerald-50 text-emerald-700',
  cancelled: 'bg-rose-50 text-rose-700',
};

function formatCurrency(value: number) {
  return new Intl.NumberFormat('vi-VN', {
    style: 'currency',
    currency: 'VND',
    maximumFractionDigits: 0,
  }).format(value);
}

function formatDate(value: string) {
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return 'Không rõ';

  return new Intl.DateTimeFormat('vi-VN', {
    day: '2-digit',
    month: '2-digit',
    year: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
  }).format(date);
}

const pageSize = 20;

function DispatchDialog({ order, close, save }: {
  order: AdminOrder;
  close: () => void;
  save: (input: AdminOrderStatusInput) => Promise<void>;
}) {
  const modal = useRef<HTMLDialogElement>(null);
  const [selfDelivery, setSelfDelivery] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  useEffect(() => {
    const dialog = modal.current!;
    dialog.showModal();
    return () => dialog.close();
  }, []);

  return (
    <dialog ref={modal} aria-labelledby="dispatch-title" onCancel={event => {
      event.preventDefault();
      if (!busy) close();
    }} className="m-auto max-h-[92dvh] w-[94vw] max-w-lg rounded-2xl p-6 text-slate-900 shadow-xl backdrop:bg-slate-950/50">
      <h2 id="dispatch-title" className="text-xl font-bold">Bàn giao đơn #{order.orderCode}</h2>
      {order.delivery ? <DeliverySummary delivery={order.delivery} /> :
        <p className="mt-3 text-sm text-amber-800">Đơn cũ chưa lưu địa chỉ. Hãy xác minh người nhận trước khi giao.</p>}
      <p className="my-4 font-semibold">{order.paymentMethod === 'COD' && order.paymentStatus === 'PENDING'
        ? 'Cần thu ' + formatCurrency(order.total) + ' khi giao hàng' : PAYMENT_LABELS[order.paymentStatus]}</p>
      <form onSubmit={async event => {
        event.preventDefault();
        if (busy) return;
        const data = new FormData(event.currentTarget);
        setBusy(true);
        setError('');
        try {
          await save(selfDelivery ? { status: 'shipping', selfDelivery: true } : {
            status: 'shipping', shippingCarrier: String(data.get('carrier')).trim(),
            trackingNumber: String(data.get('tracking')).trim(),
          });
          close();
        } catch (err) {
          setError(err instanceof Error ? err.message : 'Không thể bàn giao đơn hàng');
          setBusy(false);
        }
      }}>
        <fieldset disabled={busy} className="space-y-4 text-sm">
          <label className="flex items-center gap-2 font-medium">
            <input type="checkbox" checked={selfDelivery} onChange={e => setSelfDelivery(e.target.checked)} />
            Cửa hàng tự giao, không có mã vận đơn
          </label>
          <div hidden={selfDelivery} className="space-y-3">
            <label className="block">Đơn vị vận chuyển
              <input name="carrier" required={!selfDelivery} disabled={selfDelivery} maxLength={100} pattern=".*\S.*"
                className="mt-1 w-full rounded-lg border border-slate-300 p-3" />
            </label>
            <label className="block">Mã vận đơn
              <input name="tracking" required={!selfDelivery} disabled={selfDelivery} maxLength={100}
                pattern="[A-Za-z0-9][A-Za-z0-9._\/\-]{0,99}" title="Bắt đầu bằng chữ hoặc số. Có thể dùng dấu chấm, gạch dưới, gạch ngang và gạch chéo."
                className="mt-1 w-full rounded-lg border border-slate-300 p-3 font-mono" />
            </label>
          </div>
          <p className="text-slate-600">Kiểm tra kỹ trước khi xác nhận. Khách sẽ thấy thông tin này và đơn sẽ chuyển sang đang vận chuyển.</p>
          {error && <p role="alert" className="text-red-700">{error}</p>}
          <div className="flex justify-end gap-3">
            <button type="button" onClick={close} className="px-3 py-2">Quay lại</button>
            <button className="rounded-lg bg-slate-950 px-4 py-3 font-semibold text-white">{busy ? 'Đang lưu…' : 'Xác nhận bàn giao'}</button>
          </div>
        </fieldset>
      </form>
    </dialog>
  );
}

export function OrderManagement() {
  const [data, setData] = useState<AdminOrderListResponse | null>(null);
  const [query, setQuery] = useState('');
  const [status, setStatus] = useState<OrderStatus | ''>('');
  const [page, setPage] = useState(1);
  const [refresh, setRefresh] = useState(0);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [dispatch, setDispatch] = useState<AdminOrder | null>(null);
  const [error, setError] = useState('');

  useEffect(() => {
    let active = true;
    const timer = setTimeout(async () => {
      try {
        const result = await fetchAdminOrders(page, pageSize, status || undefined, query);
        if (!active) return;
        if (page > 1 && !result.orders.length) {
          setPage(Math.max(1, Math.ceil(result.total / pageSize)));
          return;
        }
        setData(result);
        setError('');
      } catch (err) {
        if (!active) return;
        setData(null);
        setError(err instanceof Error ? err.message : 'Không thể tải đơn hàng');
      }
      if (active) setLoading(false);
    }, query ? 300 : 0);
    return () => { active = false; clearTimeout(timer); };
  }, [query, page, status, refresh]);

  function reload() {
    setLoading(true);
    setRefresh(value => value + 1);
  }

  async function save(order: AdminOrder, input: AdminOrderStatusInput) {
    setSaving(true);
    try {
      await updateAdminOrderStatus(order.id, input);
      reload();
    } finally {
      setSaving(false);
    }
  }

  async function deliver(order: AdminOrder) {
    const codCollected = order.paymentMethod === 'COD' && order.paymentStatus === 'PENDING';
    const question = codCollected ? 'Đã giao và thu đủ ' + formatCurrency(order.total) + ' tiền COD' : 'Xác nhận giao thành công';
    if (!window.confirm(question + ' cho đơn #' + order.orderCode + '?')) return;
    try {
      await save(order, { status: 'delivered', codCollected });
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Không thể xác nhận giao hàng');
    }
  }

  const pages = Math.max(1, Math.ceil((data?.total ?? 0) / pageSize));
  return (
    <div className="min-w-0 space-y-5">
      <header className="flex items-center justify-between">
        <h2 className="text-2xl font-bold text-slate-950">Quản lý đơn hàng</h2>
        <button disabled={loading || saving} onClick={reload} className="rounded-lg border bg-white px-4 py-2 text-sm">Tải lại</button>
      </header>
      <div className="grid grid-cols-2 gap-2 lg:grid-cols-5">
        {STATUS_OPTIONS.map(option => (
          <button key={option.value} aria-pressed={status === option.value} disabled={saving}
            onClick={() => { setLoading(true); setStatus(status === option.value ? '' : option.value); setPage(1); }}
            className={'rounded-xl border p-4 text-left ' + (status === option.value ? 'border-amber-600 bg-amber-50' : 'border-slate-200 bg-white')}>
            <span className="text-sm text-slate-600">{option.label}</span>
            <strong className="mt-1 block text-xl">{data ? data.counts[option.value] ?? 0 : '…'}</strong>
          </button>
        ))}
      </div>
      <div className="flex flex-wrap gap-3">
        <input type="search" aria-label="Tìm đơn hàng" value={query} maxLength={150} disabled={saving}
          onChange={event => { setLoading(true); setPage(1); setQuery(event.target.value); }}
          placeholder="Mã đơn, vận đơn, đơn vị giao, tên, email hoặc số điện thoại"
          className="min-w-0 flex-1 rounded-lg border border-slate-200 bg-white px-4 py-3 text-sm" />
        <select aria-label="Trạng thái" value={status} disabled={saving}
          onChange={event => { setLoading(true); setPage(1); setStatus(event.target.value as OrderStatus | ''); }}
          className="rounded-lg border border-slate-200 bg-white px-3 text-sm">
          <option value="">Tất cả trạng thái</option>
          {STATUS_OPTIONS.map(option => <option key={option.value} value={option.value}>{option.label}</option>)}
        </select>
      </div>
      {error && <p role="alert" className="rounded-lg bg-red-50 p-3 text-red-800">{error}</p>}
      <div className="overflow-x-auto rounded-xl border border-slate-200 bg-white">
        <table className="w-full min-w-[800px] text-left text-sm">
          <thead className="bg-slate-50 text-slate-600">
            <tr>{['Đơn hàng', 'Khách hàng', 'Giao hàng', 'Thanh toán', 'Thao tác'].map(title =>
              <th key={title} className="p-4">{title}</th>)}</tr>
          </thead>
          <tbody className="divide-y divide-slate-100">
            {(loading || !data?.orders.length) && <tr><td colSpan={5} className="p-8 text-center text-slate-500">
              {loading ? 'Đang tải đơn hàng…' : data ? 'Không tìm thấy đơn hàng.' : 'Không tải được dữ liệu.'}
            </td></tr>}
            {!loading && data?.orders.map(order => (
              <tr key={order.id}>
                <td className="p-4"><strong>#{order.orderCode}</strong><p className="mt-1 text-xs text-slate-500">{formatDate(order.createdAt)}</p></td>
                <td className="max-w-xs break-words p-4">
                  <p>{order.customerName}</p><p className="text-xs text-slate-500">{order.customerEmail}</p>
                  {order.delivery && <DeliverySummary delivery={order.delivery} />}
                </td>
                <td className="max-w-52 break-words p-4">
                  <span className={'inline-block rounded-full px-3 py-1 text-xs font-bold ' + STATUS_BADGE[order.status]}>
                    {STATUS_OPTIONS.find(option => option.value === order.status)?.label}
                  </span>
                  {order.shippingCarrier && <p className="mt-2">{order.shippingCarrier}</p>}
                  {order.trackingNumber && <code className="select-all break-all">{order.trackingNumber}</code>}
                </td>
                <td className="p-4"><strong>{formatCurrency(order.total)}</strong>
                  <p className="mt-1 text-xs text-slate-600">{order.paymentMethod} · {PAYMENT_LABELS[order.paymentStatus]}</p>
                </td>
                <td className="p-4">
                  {order.cancellationPending ? <a href="/admin/cancellations" className="text-rose-700 underline">Chờ duyệt hủy</a>
                    : order.allowedStatuses.includes('shipping') ?
                      <button disabled={saving} onClick={() => setDispatch(order)} className="rounded-lg bg-slate-950 px-4 py-2 font-semibold text-white">Bàn giao</button>
                    : order.allowedStatuses.includes('delivered') ?
                      <button disabled={saving} onClick={() => deliver(order)} className="rounded-lg bg-emerald-800 px-4 py-2 font-semibold text-white">Xác nhận đã giao</button>
                    : '—'}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <nav aria-label="Trang đơn hàng" className="flex flex-wrap items-center justify-end gap-4 text-sm">
        <span>{data?.total ?? 0} đơn · Trang {page}/{pages}</span>
        <button className="disabled:opacity-40" disabled={loading || saving || page <= 1} onClick={() => { setLoading(true); setPage(page - 1); }}>Trước</button>
        <button className="disabled:opacity-40" disabled={loading || saving || page >= pages} onClick={() => { setLoading(true); setPage(page + 1); }}>Sau</button>
      </nav>
      {dispatch && <DispatchDialog order={dispatch} close={() => setDispatch(null)} save={input => save(dispatch, input)} />}
    </div>
  );
}
