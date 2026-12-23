import { useEffect, useState } from 'react';
import { Link, useLocation } from 'react-router-dom';
import { StoreIcon } from '../components/StoreIcon';
import { verifyEmail } from '../services/auth';
import { RegistrationError } from '../services/registration';

export function VerifyEmailPage() {
  const { hash } = useLocation();
  const [state, setState] = useState<'pending' | 'done' | 'error'>('pending');
  const [error, setError] = useState('');
  const [retry, setRetry] = useState(0);

  useEffect(() => {
    let active = true;
    // Keep the one-time token out of HTTP URLs and avoid sending twice in Strict Mode.
    const timer = window.setTimeout(async () => {
      try {
        const token = hash.slice(1);
        if (!/^[a-f0-9]{64}$/.test(token)) throw new RegistrationError('Liên kết xác nhận không hợp lệ.');
        await verifyEmail(token);
        if (!active) return;
        window.history.replaceState(window.history.state, '', window.location.pathname);
        setState('done');
      } catch (err) {
        if (!active) return;
        setError(err instanceof RegistrationError
          ? err.message : 'Chưa thể xác nhận email. Vui lòng thử lại sau ít phút.');
        setState('error');
      }
    }, 0);
    return () => {
      active = false;
      window.clearTimeout(timer);
    };
  }, [hash, retry]);

  return (
    <main className="grid min-h-screen place-items-center p-5">
      <section aria-live="polite" className="w-full max-w-md space-y-5 rounded-3xl border border-stone-200 bg-white p-7 text-center shadow-sm">
        <StoreIcon name={state === 'done' ? 'check_circle' : 'mail'} size={40} className="mx-auto text-orange-800" />
        {state === 'pending' && <h1 className="text-2xl">Đang xác nhận email…</h1>}
        {state === 'done' && <>
          <h1 className="text-3xl">Đăng ký thành công</h1>
          <p>Email đã được xác nhận. Bạn có thể đăng nhập ngay.</p>
        </>}
        {state === 'error' && <>
          <h1 className="text-2xl">Chưa thể xác nhận email</h1>
          <p>{error}</p>
          <button className="font-semibold text-orange-800" onClick={() => {
            setState('pending');
            setRetry(retry + 1);
          }}>Thử lại</button>
          <Link className="block underline" to="/register">Đăng ký lại để nhận liên kết mới</Link>
        </>}
        {state !== 'pending' && <Link className="block rounded-xl bg-stone-900 py-3 font-semibold text-white" to="/login">Đăng nhập</Link>}
      </section>
    </main>
  );
}
