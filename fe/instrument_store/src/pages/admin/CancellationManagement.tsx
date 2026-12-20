import { useEffect, useState, type FormEvent } from 'react';
import { useSearchParams } from 'react-router-dom';
import { dateTime, detail, downloadReceipt, labels, money, queue, refund, review,
  type Cancellation, type CancellationStatus } from '../../services/cancellations';

const tabs = [
  ['REQUESTED', 'Chờ duyệt'], ['REFUND_PENDING', 'Chờ hoàn tiền'],
  ['REFUNDED', 'Đã xử lý'], ['REJECTED', 'Đã từ chối'],
] as const;
const primary = 'rounded-lg bg-slate-900 px-4 py-2.5 text-sm font-semibold text-white disabled:opacity-50';
const input = 'mt-2 w-full rounded-lg border border-slate-300 px-3 py-2.5 text-sm';
const failure = (e: unknown) => e instanceof Error ? e.message : 'Vui lòng thử lại.';

export function CancellationManagement() {
  const [params, setParams] = useSearchParams();
  const id = params.get('id');
  const [tab, setTab] = useState<CancellationStatus>('REQUESTED');
  const [page, setPage] = useState(1);
  const [rows, setRows] = useState<Cancellation[]>([]);
  const [total, setTotal] = useState(0);
  const [selected, setSelected] = useState<Cancellation>();
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  const [revision, setRevision] = useState(0);

  useEffect(() => {
    let live = true;
    queue(tab, page).then(data => {
      if (!live) return;
      setRows(data.items);
      setTotal(data.total);
    }).catch(e => { if (live) setError(failure(e)); })
      .finally(() => { if (live) setLoading(false); });
    return () => { live = false; };
  }, [page, tab, revision]);

  useEffect(() => {
    if (!id) return;
    let live = true;
    detail(id).then(data => { if (live) setSelected(data); })
      .catch(e => { if (live) setError(failure(e)); });
    return () => { live = false; };
  }, [id]);

  function show(next?: string) {
    setError('');
    setNotice('');
    setSelected(undefined);
    setParams(next ? { id: next } : {}, { replace: true });
  }
  function switchTab(status: CancellationStatus, target = 1) {
    show();
    setLoading(true);
    setTab(status);
    setPage(target);
    setRevision(v => v + 1);
  }
  async function process(action: () => Promise<Cancellation>) {
    setBusy(true);
    setError('');
    try {
      const result = await action();
      switchTab(result.status === 'CANCELLED' ? 'REFUNDED' : result.status);
      setNotice('#' + result.orderCode + ' · ' + labels[result.status]);
      window.dispatchEvent(new Event('cancellations-changed'));
    } catch (e) { setError(failure(e)); }
    finally { setBusy(false); }
  }
  function recordRefund(event: FormEvent<HTMLFormElement>, item: Cancellation) {
    event.preventDefault();
    const data = new FormData(event.currentTarget);
    const file = data.get('receipt');
    if (file instanceof File && file.size > 2097152) { setError('Ảnh biên lai tối đa 2 MB.'); return; }
    if (!window.confirm('Xác nhận bạn đã chuyển ' + money(item.amount) + ' cho đơn #' + item.orderCode + '? Hệ thống chỉ ghi nhận giao dịch.')) return;
    process(() => refund(item.id, String(data.get('reference')).trim(), file instanceof File && file.size ? file : undefined));
  }

  const item = selected?.id === id ? selected : undefined;
  return <section className="mx-auto max-w-6xl space-y-5 p-2 text-slate-900 md:p-5">
    <div className="flex items-center justify-between gap-3">
      <h1 className="text-2xl font-bold">Hủy đơn &amp; Hoàn tiền</h1>
      <button disabled={busy} onClick={() => switchTab(tab, page)} className="text-sm font-semibold underline">Làm mới</button>
    </div>
    <div className="flex flex-wrap gap-2">
      {tabs.map(([key, name]) => <button key={key} disabled={busy} onClick={() => switchTab(key)}
        className={'rounded-full px-4 py-2 text-sm font-medium ' + (key === tab ? 'bg-slate-900 text-white' : 'border bg-white')}>
        {name}{key === tab && !loading ? ' (' + total + ')' : ''}
      </button>)}
    </div>
    {error && <p role="alert" className="rounded-lg bg-rose-50 p-4 text-rose-800">{error}</p>}
    {notice && <p role="status" className="rounded-lg bg-emerald-50 p-4 text-emerald-800">{notice}</p>}
    <div className="grid items-start gap-5 xl:grid-cols-2">
      <div className="divide-y rounded-xl border bg-white">
        {loading ? <p className="p-6">Đang tải…</p> : !rows.length ? <p className="p-6 text-sm text-slate-500">Không có yêu cầu trong mục này.</p>
          : rows.map(row => <button key={row.id} disabled={busy} onClick={() => { if (row.id !== id) show(row.id); }}
            className={'block w-full p-5 text-left hover:bg-slate-50 ' + (row.id === id ? 'bg-amber-50' : '')}>
            <span className="flex flex-wrap justify-between gap-2 font-semibold"><span>#{row.orderCode}</span><span>{money(row.amount)}</span></span>
            <span className="mt-2 block break-words text-sm">{row.customerName || row.customerEmail} · {row.reason}</span>
            <span className="mt-1 block text-xs text-slate-500">{dateTime(row.requestedAt)} · {labels[row.status]}</span>
          </button>)}
        {total > 20 && <div className="flex justify-between p-4 text-sm">
          <button disabled={busy || page === 1} onClick={() => switchTab(tab, page - 1)}>Trước</button>
          <span>{page} / {Math.ceil(total / 20)}</span>
          <button disabled={busy || page * 20 >= total} onClick={() => switchTab(tab, page + 1)}>Sau</button>
        </div>}
      </div>
      <div key={id} className="space-y-4 rounded-xl border bg-white p-6 text-sm">
        {!item ? <p className="text-slate-500">{id ? 'Đang mở yêu cầu…' : 'Chọn một yêu cầu để xem thông tin và xử lý.'}</p> : <>
          <div className="flex justify-between gap-2"><h2 className="text-lg font-bold">#{item.orderCode}</h2>
            <button disabled={busy} onClick={() => show()} className="underline">Đóng</button></div>
          <p className="font-semibold text-amber-800">{labels[item.status]} · {money(item.amount)}</p>
          <p className="break-words">{item.customerName} · {item.customerEmail}</p>
          <p>{item.paymentMethod}{item.payosOrderCode && ' · Mã PayOS ' + item.payosOrderCode}</p>
          <p className="break-words">{dateTime(item.requestedAt)} · {item.reason}</p>
          {item.note && <p className="whitespace-pre-wrap break-words">{item.note}</p>}
          {item.bank && <div className="space-y-2 rounded-lg bg-amber-50 p-4">
            <strong>Tài khoản khách cung cấp</strong>
            <p className="break-words">{item.bank.bankName} · {item.bank.holder}</p>
            <p className="select-all break-all font-mono text-lg">{item.bank.accountNumber}</p>
            <p className="text-xs text-amber-900">Đối chiếu với giao dịch gốc và xác minh người nhận trước khi chuyển khoản.</p>
          </div>}
          {item.reviewedAt && <p className="break-words text-xs text-slate-600">Xử lý lúc {dateTime(item.reviewedAt)} · Admin {item.reviewedBy}</p>}
          {item.rejectionReason && <p>Lý do từ chối: {item.rejectionReason}</p>}
          {item.status === 'REQUESTED' && <>
            <button className={primary} disabled={busy} onClick={() => {
              if (window.confirm('Duyệt hủy #' + item.orderCode + ', hoàn kho và lượt voucher? Thao tác này không chuyển tiền.')) {
                process(() => review(item.id, true, ''));
              }
            }}>Duyệt hủy và hoàn kho</button>
            <form className="border-t pt-4" onSubmit={event => {
              event.preventDefault();
              const reason = String(new FormData(event.currentTarget).get('reason'));
              process(() => review(item.id, false, reason));
            }}>
              <label>Lý do nếu từ chối<textarea name="reason" className={input} required maxLength={500} /></label>
              <button disabled={busy} className="mt-2 font-semibold text-rose-700">Từ chối yêu cầu</button>
            </form>
          </>}
          {item.status === 'REFUND_PENDING' && <form className="space-y-4" onSubmit={event => recordRefund(event, item)}>
            <p className="font-medium">Chuyển khoản thủ công {money(item.amount)} trước khi xác nhận.</p>
            <label className="block">Mã giao dịch ngân hàng<input name="reference" required minLength={3} maxLength={100} className={input}/></label>
            <label className="block">Biên lai (PNG hoặc JPEG, tối đa 2 MB, tùy chọn)<input name="receipt" type="file" accept="image/png,image/jpeg" className="mt-2 block w-full"/></label>
            <label className="flex gap-2"><input type="checkbox" required/>Tôi đã chuyển đủ tiền và kiểm tra giao dịch thành công.</label>
            <button disabled={busy} className={primary}>Xác nhận đã hoàn tiền</button>
          </form>}
          {item.refundedAt && <p className="break-words">Mã giao dịch <strong>{item.refundRef}</strong> · {dateTime(item.refundedAt)} · Admin {item.refundedBy}</p>}
          {item.hasReceipt && <button className="underline" onClick={() => downloadReceipt(item.id).catch(e => setError(failure(e)))}>Tải ảnh biên lai</button>}
        </>}
      </div>
    </div>
  </section>;
}
