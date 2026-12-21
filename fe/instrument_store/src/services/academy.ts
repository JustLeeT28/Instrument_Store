import { API_BASE } from './api';

export type Course = {id:string; title:string; description:string; accepting:boolean};
export type Enrollment = {id:string; courseId:string; availability:string; name?:string; email?:string};
export type Lesson = {id:string; enrollmentId:string; start:string; end:string; teacher:string; room:string; cancelled:boolean};
export type Plan = {courses:Course[]; enrollments:Enrollment[]; lessons:Lesson[]};

export async function academy<T = void>(path:string, method = 'GET', body?:object):Promise<T> {
  const token = localStorage.getItem('token');
  const headers = new Headers();
  if (token && path !== '/courses') headers.set('Authorization','Bearer ' + token);
  if (body) headers.set('Content-Type','application/json');
  const res = await fetch(API_BASE + path, {method, headers, body:JSON.stringify(body), cache:'no-store'});
  if (!res.ok) {
    const data = await res.json().catch(() => null);
    throw new Error(data?.message || 'Không thể xử lý yêu cầu. Hãy thử lại.');
  }
  return method === 'GET' ? res.json() : undefined as T;
}

export const lessonTime = (value:string) => Date.parse(value + '+07:00');
export const dayLabel = (value:string) => new Date(lessonTime(value)).toLocaleDateString('vi-VN', {
  timeZone:'Asia/Ho_Chi_Minh', weekday:'long', day:'2-digit', month:'2-digit', year:'numeric'
});
