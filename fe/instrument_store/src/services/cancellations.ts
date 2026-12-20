import { API_BASE } from './api';
import type { PaymentConfirmation } from './orders';

export type CancellationStatus = 'REQUESTED' | 'REJECTED' | 'REFUND_PENDING' | 'REFUNDED' | 'CANCELLED';
export type Bank = { bankName: string; accountNumber: string; holder: string };
export type Cancellation = {
  id: string; orderId: string; orderCode: string; status: CancellationStatus;
  reason: string; note?: string; amount: number; paymentMethod: string;
  customerName?: string; customerEmail?: string; payosOrderCode?: number;
  requestedAt: string; reviewedAt?: string; rejectionReason?: string;
  refundRef?: string; refundedAt?: string; hasReceipt: boolean; bank?: Bank;
  reviewedBy?: string; refundedBy?: string;
};
export type PendingLink = { payosOrderCode: number; checkoutUrl?: string; expiresAt: string; total: number };
export const labels: Record<CancellationStatus,string> = {
  REQUESTED: 'Chờ duyệt hủy', REJECTED: 'Đã từ chối', REFUND_PENDING: 'Chờ hoàn tiền',
  REFUNDED: 'Đã hoàn tiền', CANCELLED: 'Đã hủy, không cần hoàn tiền',
};
export const money = (v: number) => v.toLocaleString('vi-VN', { style: 'currency', currency: 'VND' });
export const dateTime = (v: string) => new Date(v).toLocaleString('vi-VN');

async function request(path: string, body?: object) {
  const token = localStorage.getItem('token');
  if (!token) throw new Error('Vui lòng đăng nhập lại.');
  const headers = new Headers({ Authorization: 'Bearer ' + token });
  if (body && !(body instanceof FormData)) headers.set('Content-Type', 'application/json');
  const response = await fetch(API_BASE + path, {
    method: body ? 'POST' : 'GET', headers, cache: 'no-store',
    body: body instanceof FormData ? body : JSON.stringify(body),
  });
  if (!response.ok) {
    const error = await response.json().catch(() => null);
    throw new Error(error?.message || 'Không thể xử lý yêu cầu. Vui lòng thử lại.');
  }
  return response;
}
async function json<T>(path: string, body?: object): Promise<T> {
  return (await request(path, body)).json();
}
const admin = '/orders/admin/cancellations';
const mine = (id: string) => '/orders/' + encodeURIComponent(id) + '/cancellations';
export const getRequests = (id: string) => json<Cancellation[]>(mine(id));
export const submitRequest = (id: string, reason: string, note: string, bank?: Bank) =>
  json<Cancellation>(mine(id), { reason, note, bank });
export const getPending = () => json<PendingLink[]>('/payments/payos/pending');
export const cancelLink = (code: number) => json<PaymentConfirmation>('/payments/payos/' + code + '/cancel', {});
export const queue = (status: CancellationStatus = 'REQUESTED', page = 1) =>
  json<{items: Cancellation[]; total: number; pending: number}>(admin + '?status=' + status + '&page=' + page);
export const detail = (id: string) => json<Cancellation>(admin + '/' + encodeURIComponent(id));
export const review = (id: string, approve: boolean, reason: string) =>
  json<Cancellation>(admin + '/' + id + (approve ? '/approve' : '/reject'), { reason });
export function refund(id: string, reference: string, file?: File) {
  const data = new FormData();
  data.set('reference', reference);
  if (file) data.set('receipt', file);
  return json<Cancellation>(admin + '/' + id + '/refund', data);
}
export async function downloadReceipt(id: string) {
  const blob = await (await request(admin + '/' + id + '/receipt')).blob();
  const a = document.createElement('a');
  a.href = URL.createObjectURL(blob);
  a.download = 'bien-lai-' + id + '.png';
  a.click();
  window.setTimeout(() => URL.revokeObjectURL(a.href), 30000);
}
