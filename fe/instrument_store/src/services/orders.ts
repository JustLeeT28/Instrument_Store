import { API_BASE } from './api';

export type OrderStatus = 'pending_payment' | 'preparing' | 'shipping' | 'delivered' | 'cancelled';

export const PAYMENT_LABELS = {
  PENDING: 'Chờ thanh toán',
  PAID: 'Đã thanh toán',
  REVIEW_REQUIRED: 'Cần đối soát',
  CANCELLED: 'Đã hủy thanh toán',
  REFUND_PENDING: 'Chờ hoàn tiền',
  REFUNDED: 'Đã hoàn tiền',
} as const;
export type PaymentStatus = keyof typeof PAYMENT_LABELS;

export type OrderItem = {
  id: string;
  productName: string;
  variantName: string | null;
  unitPrice: number;
  quantity: number;
  lineTotal: number;
  image?: string | null;
};

export type Delivery = {
  recipient: string;
  phone: string;
  line1: string;
  ward: string;
  city: string;
  note?: string | null;
};

export type OrderEvent = {
  status: OrderStatus;
  paymentStatus: PaymentStatus;
  event: 'STATUS' | 'MIGRATION' | 'CANCEL_APPROVED' | 'CANCEL_REJECTED' | 'MANUAL_REFUND';
  changedAt: string;
};

export type Order = {
  shippingCarrier?: string | null;
  trackingNumber?: string | null;
  history?: OrderEvent[] | null;
  delivery?: Delivery | null;
  id: string;
  orderCode: string;
  couponCode?: string | null;
  status: OrderStatus;
  paymentStatus: PaymentStatus;
  subtotal: number;
  discountAmount: number;
  shippingFee: number;
  total: number;
  paymentMethod: string;
  createdAt: string;
  items: OrderItem[];
};

export type OrderListResponse = {
  orders: Order[];
  total: number;
  page: number;
  size: number;
};

export type CheckoutRequest = {
  productIds: string[];
  couponCode?: string;
  paymentMethod: 'PAYOS' | 'COD';
  delivery: Delivery;
  expectedTotal: number;
};

export type Quote = Pick<Order, 'subtotal' | 'discountAmount' | 'shippingFee' | 'total'>;

export type CheckoutResponse = {
  orderId?: string | null;
  checkoutUrl?: string | null;
  payosOrderCode?: number | null;
  expiresAt?: string;
};

async function readErrorMessage(res: Response) {
  const text = await res.text();
  try {
    const parsed = JSON.parse(text);
    if (typeof parsed?.message === 'string' && parsed.message.trim()) {
      return parsed.message;
    }
  } catch {
    // Fall back to raw text
  }
  return text || 'Co loi xay ra';
}

function getAuthHeaders() {
  const token = localStorage.getItem('token');
  if (!token) {
    throw new Error('Vui long dang nhap');
  }
  return {
    Authorization: `Bearer ${token}`,
    'Content-Type': 'application/json',
  };
}

export async function fetchOrders(page = 1, size = 10): Promise<OrderListResponse> {
  const res = await fetch(`${API_BASE}/orders?page=${page}&size=${size}`, {
    headers: getAuthHeaders(),
  });

  if (!res.ok) throw new Error(await readErrorMessage(res));
  return res.json();
}

export async function fetchOrderById(orderId: string): Promise<Order> {
  const res = await fetch(`${API_BASE}/orders/${orderId}`, {
    headers: getAuthHeaders(),
  });

  if (!res.ok) throw new Error(await readErrorMessage(res));
  return res.json();
}

export async function previewCheckout(productIds: string[], couponCode?: string): Promise<Quote> {
  const res = await fetch(`${API_BASE}/orders/checkout/preview`, {
    method: 'POST',
    headers: getAuthHeaders(),
    body: JSON.stringify({ productIds, couponCode }),
  });
  if (!res.ok) throw new Error(await readErrorMessage(res));
  return res.json();
}

export async function checkout(request: CheckoutRequest): Promise<CheckoutResponse> {
  const res = await fetch(`${API_BASE}/orders/checkout`, {
    method: 'POST',
    headers: getAuthHeaders(),
    body: JSON.stringify(request),
  });

  if (!res.ok) throw new Error(await readErrorMessage(res));
  return res.json();
}

export type PaymentConfirmation =
  | { success: true; status: 'COMPLETED'; orderId: string }
  | { success: false; status: 'PENDING' | 'CANCELLED'; orderId: null };

export async function confirmPayosPayment(payosOrderCode: string): Promise<PaymentConfirmation> {
  const res = await fetch(`${API_BASE}/payments/payos/confirm/${encodeURIComponent(payosOrderCode)}`, {
    method: 'POST',
    headers: getAuthHeaders(),
  });

  if (!res.ok) throw new Error(await readErrorMessage(res));
  return res.json();
}
