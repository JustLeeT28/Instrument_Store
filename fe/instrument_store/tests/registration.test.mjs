import test from 'node:test';
import assert from 'node:assert/strict';
import { RegistrationError, submitRegistration } from '../src/services/registration.ts';

const submit = (action = 'register') => submitRegistration('https://example.test', action, {});

for (const [name, response, expected, action] of [
  ['network failure', () => { throw new TypeError('Failed to fetch'); }, /kiểm tra kết nối mạng/],
  ['duplicate', () => new Response(null, { status: 409 }), /đã được đăng ký/],
  ['resend cooldown', () => new Response(null, { status: 429 }), /60 giây/],
  ['rate limit', () => new Response(null, { status: 429, headers: { 'Retry-After': '125' } }), /125 giây/],
  ['mail unavailable', () => Response.json({}, { status: 503 }), /Chưa gửi được email/],
  ['gateway error', () => new Response('<html>Bad Gateway</html>', { status: 502 }), /Hệ thống/],
  ['internal details', () => Response.json({message: 'SQL failure'}, { status: 500 }), /Hệ thống/],
  ['invalid response', () => new Response('<html>Unexpected</html>'), /kiểm tra hộp thư/],
  ['unexpected success', () => Response.json({}), /Hệ thống/],
  ['expired token', () => new Response(null, { status: 400 }), /hết hạn/, 'verify-email'],
]) {
  test(name, async t => {
    t.mock.method(globalThis, 'fetch', response);
    await assert.rejects(submit(action), error => {
      assert.ok(error instanceof RegistrationError);
      assert.match(error.message, expected);
      assert.doesNotMatch(error.message, /Failed to fetch|SQL|html|Bad Gateway/);
      return true;
    });
  });
}

test('timeout stops the request without submitting twice', async t => {
  t.mock.timers.enable({ apis: ['setTimeout'] });
  const request = t.mock.method(globalThis, 'fetch', (_, {signal}) =>
    new Promise((_, reject) => signal.addEventListener('abort', () => reject(signal.reason))));
  const result = submit();
  t.mock.timers.tick(30000);
  await assert.rejects(result, /phản hồi quá lâu/);
  assert.equal(request.mock.callCount(), 1);
});

test('registration and email confirmation accept the expected responses', async t => {
  t.mock.method(globalThis, 'fetch', url => url.endsWith('/register')
    ? Response.json({ verificationRequired: true }) : new Response(null, {status: 204}));
  await submit();
  await submit('verify-email');
});
