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

class UnconfirmedRequest extends Error {}

export async function academy<T = void>(path:string, method = 'GET', body?:object):Promise<T> {
  const token = localStorage.getItem('token');
  const headers = new Headers();
  if (token && path !== '/courses' && path !== '/teachers') headers.set('Authorization','Bearer ' + token);
  if (body) headers.set('Content-Type','application/json');
  const res = await fetch(API_BASE + path, {method, headers, body:JSON.stringify(body), cache:'no-store'})
    .catch(error=>{
      if (!(error instanceof TypeError)) throw error;
      throw new UnconfirmedRequest(navigator.onLine
        ? 'Chưa nhận được phản hồi từ máy chủ. Vui lòng kiểm tra lại dữ liệu trước khi thử lại.'
        : 'Thiết bị đang ngoại tuyến. Vui lòng kết nối mạng và thử lại.');
    });
  if (!res.ok) {
    if (res.status===401) throw new Error('Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.');
    if (res.status===403) throw new Error('Bạn không có quyền thực hiện thao tác này.');
    if ([502,503,504].includes(res.status)) throw new UnconfirmedRequest('Máy chủ đang bận. Vui lòng thử lại sau ít phút.');
    if (res.status>=500) throw new Error('Máy chủ gặp lỗi khi xử lý yêu cầu. Vui lòng thử lại sau.');
    const data = await res.json().catch(() => null);
    throw new Error(data?.message || 'Không thể xử lý yêu cầu. Hãy thử lại.');
  }
  if (method !== 'GET' && !path.startsWith('/academy/notifications')) window.dispatchEvent(new Event('academy-change'));
  return method === 'GET' ? res.json() : undefined as T;
}

export async function createTeacher(input:Omit<Teacher,'id'>, existing:Teacher[]) {
  const path = '/admin/academy/teachers';
  const normalized = (value:string)=>value.trim().replace(/\s+/g,' ');
  const sameName = (t:Teacher)=>normalized(t.name).toLowerCase()===normalized(input.name).toLowerCase();
  if (existing.some(sameName)) throw new Error('Tên giáo viên đã tồn tại. Hãy thêm tên phân biệt.');
  for (let attempt=0;attempt<2;attempt++) {
    try {
      await academy(path,'POST',input);
      return;
    } catch (error) {
      if (!(error instanceof UnconfirmedRequest) || !navigator.onLine) throw error;
      // A dropped response does not mean the insert failed. Check unpublished profiles too.
      const plan = await academy<Plan>('/admin/academy').catch(()=>{
        throw new Error('Chưa xác nhận được giáo viên đã được thêm hay chưa. Hãy tải lại danh sách trước khi thử lại.');
      });
      const found = plan.teachers.find(sameName);
      if (found) {
        if (Object.entries(input).every(([key,value])=>found[key as keyof Teacher]===
          (typeof value==='string' ? normalized(value) : value))) return;
        throw new Error('Đã có giáo viên cùng tên nhưng khác thông tin. Hãy kiểm tra danh sách giáo viên.',{cause:error});
      }
      if (attempt===1) throw new Error('Chưa thấy giáo viên trong danh sách sau khi thử lại. Vui lòng kiểm tra danh sách trước khi lưu tiếp.',{cause:error});
    }
  }
}

export const dayLabel = (value:string) => new Date(lessonTime(value)).toLocaleDateString('vi-VN', {
  timeZone:'Asia/Ho_Chi_Minh', weekday:'long', day:'2-digit', month:'2-digit', year:'numeric'
});
