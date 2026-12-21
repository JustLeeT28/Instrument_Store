import type { Delivery } from '../services/orders';

export function DeliverySummary({ delivery }: { delivery: Delivery }) {
  return (
    <section className="mt-3 min-w-48 whitespace-normal break-words rounded-xl bg-slate-50 p-3 text-sm text-slate-700">
      <h3 className="mb-1 text-xs font-bold uppercase tracking-wider text-slate-500">Giao hàng</h3>
      <p className="font-semibold">{delivery.recipient} · <a href={'tel:' + delivery.phone}>{delivery.phone}</a></p>
      <p>{[delivery.line1, delivery.ward, delivery.city].join(', ')}</p>
      {delivery.note && <p className="mt-1 italic">{delivery.note}</p>}
    </section>
  );
}
