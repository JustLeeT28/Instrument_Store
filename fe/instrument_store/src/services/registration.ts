export class RegistrationError extends Error {}

type Action = 'register' | 'verify-email';

function responseMessage(res: Response, action: Action) {
  switch (res.status) {
    case 400:
    case 422:
      return action === 'register'
        ? 'Vui lòng kiểm tra lại họ tên, email và mật khẩu.'
        : 'Liên kết không hợp lệ, đã được sử dụng hoặc đã hết hạn. Hãy mở liên kết mới nhất trong email.';
    case 409:
      return 'Email này đã được đăng ký. Hãy đăng nhập hoặc dùng email khác.';
    case 429: {
      const seconds = Number(res.headers.get('Retry-After'));
      if (Number.isInteger(seconds) && seconds > 0) {
        return `Bạn đã gửi quá nhiều yêu cầu. Vui lòng thử lại sau ${seconds} giây.`;
      }
      return action === 'register'
        ? 'Vui lòng kiểm tra hộp thư và chờ 60 giây trước khi yêu cầu gửi lại email.'
        : 'Bạn đã thử quá nhiều lần. Vui lòng thử lại sau ít phút.';
    }
    default:
      return 'Hệ thống tạm thời chưa xử lý được yêu cầu. Vui lòng thử lại sau ít phút.';
  }
}

export async function submitRegistration(base: string, action: Action, data: object) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 30000);
  const retry = action === 'register'
    ? 'Hãy kiểm tra hộp thư trước khi thử lại.'
    : 'Vui lòng thử lại sau ít phút.';
  try {
    const res = await fetch(`${base}/auth/${action}`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(data),
      signal: controller.signal,
    });
    if (action === 'verify-email' && res.status === 204) return;
    if (action === 'register' && res.status === 503 &&
        res.headers.get('Content-Type')?.includes('application/json')) {
      throw new RegistrationError('Chưa gửi được email xác nhận. Vui lòng thử lại sau ít phút.');
    }
    if (action === 'register' && res.ok && (await res.json())?.verificationRequired === true) return;
    throw new RegistrationError(responseMessage(res, action));
  } catch (error) {
    if (error instanceof RegistrationError) throw error;
    if (controller.signal.aborted) throw new RegistrationError(`Máy chủ phản hồi quá lâu. ${retry}`);
    if (error instanceof TypeError) {
      throw new RegistrationError('Không thể kết nối đến máy chủ. Vui lòng kiểm tra kết nối mạng và thử lại.');
    }
    throw new RegistrationError(`Chưa nhận được kết quả từ máy chủ. ${retry}`);
  } finally {
    clearTimeout(timer);
  }
}
