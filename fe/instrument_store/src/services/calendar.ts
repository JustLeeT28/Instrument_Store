import type { Lesson, Plan } from './academy';

const dayMs = 86400000;
export const lessonTime = (value:string) => Date.parse(value + '+07:00');
export const inVietnam = (now:number) => new Date(now + 7 * 3600000).toISOString().slice(0,10);

export function weekDays(date:string, offset=0) {
  const day = Date.parse(date + 'T00:00:00Z');
  const monday = day - ((new Date(day).getUTCDay() + 6) % 7) * dayMs + offset * dayMs * 7;
  return Array.from({length:7}, (_,i) => new Date(monday + i*dayMs).toISOString().slice(0,10));
}

function stamp(ms:number) {
  return new Date(ms).toISOString().replace(/[-:]/g,'').replace(/\.\d+Z$/, 'Z');
}

function escapeText(value:string) {
  return value.replace(/[\\,;]/g, '\\$&').replace(/\r\n?|\n/g,'\\n');
}

// A folded iCalendar content line is at most 75 UTF-8 bytes, including the continuation space.
function fold(line:string) {
  const encoder = new TextEncoder();
  let result = '', size = 0;
  for (const char of line) {
    const bytes = encoder.encode(char).length;
    if (size + bytes > 75) {
      result += '\r\n ';
      size = 1;
    }
    result += char;
    size += bytes;
  }
  return result;
}

export function calendarFile(plan:Plan, lessons:Lesson[], now:number) {
  const titles = new Map(plan.courses.map(c=>[c.id,c.title]));
  const courses = new Map(plan.enrollments.map(e=>[e.id,titles.get(e.courseId)]));
  const lines = ['BEGIN:VCALENDAR','VERSION:2.0','PRODID:-//Melody House//Lessons//VI','CALSCALE:GREGORIAN'];
  for (const lesson of lessons) {
    if (lesson.cancelled || lessonTime(lesson.end) <= now) continue;
    lines.push('BEGIN:VEVENT','UID:'+lesson.id+'@melody-house','DTSTAMP:'+stamp(now),
      'DTSTART:'+stamp(lessonTime(lesson.start)),'DTEND:'+stamp(lessonTime(lesson.end)),
      'SUMMARY:'+escapeText('Học '+(courses.get(lesson.enrollmentId) ?? 'nhạc cụ')),
      'DESCRIPTION:'+escapeText('Giáo viên '+lesson.teacher),
      'LOCATION:'+escapeText(lesson.room),'END:VEVENT');
  }
  return lines.concat('END:VCALENDAR','').map(fold).join('\r\n');
}

export function downloadCalendar(plan:Plan, lessons:Lesson[]) {
  const blob = new Blob([calendarFile(plan,lessons,Date.now())],{type:'text/calendar;charset=utf-8'});
  const url = URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.download = 'melody-house.ics';
  document.body.append(link);
  link.click();
  link.remove();
  window.setTimeout(()=>URL.revokeObjectURL(url),30000);
}
