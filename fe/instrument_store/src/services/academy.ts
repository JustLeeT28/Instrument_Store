import { lessonTime } from './calendar';
import { API_BASE } from './api';

export type Course = {id:string; title:string; description:string; accepting:boolean};
export type Enrollment = {id:string; courseId:string; availability:string; name?:string; email?:string};
export type Lesson = {id:string; enrollmentId:string; start:string; end:string; teacherId:number; roomId:number; teacher:string; room:string; cancelled:boolean; makeupFor?:string|null};
export type LessonChange = {
  id:string; lessonId:string; original:string; proposed:string; reason:string;
  status:'PENDING'|'APPROVED'|'REJECTED'|'WITHDRAWN'|'SUPERSEDED'|'EXPIRED'; response?:string;
};
export type Teacher = {
  id:number; name:string; specialty:string; photo:string; experience:number;
  bio:string; credentials:string; active:boolean; published:boolean;
};
export type Room = {id:number; name:string; capacity:number|null; active:boolean};
export type Plan = {teachers:Teacher[]; rooms:Room[]; courses:Course[]; enrollments:Enrollment[]; lessons:Lesson[]; changes:LessonChange[]};

export async function academy<T = void>(path:string, method = 'GET', body?:object):Promise<T> {
  const token = localStorage.getItem('token');
  const headers = new Headers();
  if (token && path !== '/courses' && path !== '/teachers') headers.set('Authorization','Bearer ' + token);
  if (body) headers.set('Content-Type','application/json');
  const res = await fetch(API_BASE + path, {method, headers, body:JSON.stringify(body), cache:'no-store'});
  if (!res.ok) {
    const data = await res.json().catch(() => null);
    throw new Error(data?.message || 'Không thể xử lý yêu cầu. Hãy thử lại.');
  }
  if (method !== 'GET' && !path.startsWith('/academy/notifications')) window.dispatchEvent(new Event('academy-change'));
  return method === 'GET' ? res.json() : undefined as T;
}

export const dayLabel = (value:string) => new Date(lessonTime(value)).toLocaleDateString('vi-VN', {
  timeZone:'Asia/Ho_Chi_Minh', weekday:'long', day:'2-digit', month:'2-digit', year:'numeric'
});
