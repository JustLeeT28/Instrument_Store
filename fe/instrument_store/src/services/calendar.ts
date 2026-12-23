import type { Lesson, Plan } from './academy';

const dayMs = 86400000;
export const lessonTime = (value:string) => Date.parse(value + '+07:00');
export const inVietnam = (now:number) => new Date(now + 7 * 3600000).toISOString().slice(0,10);

export function weekDays(date:string, offset=0) {
  const day = Date.parse(date + 'T00:00:00Z');
  const monday = day - ((new Date(day).getUTCDay() + 6) % 7) * dayMs + offset * dayMs * 7;
  return Array.from({length:7}, (_,i) => new Date(monday + i*dayMs).toISOString().slice(0,10));
}

export function shiftMonth(month:string, delta:number) {
  const first = new Date(month+'-01T00:00:00Z');
  first.setUTCMonth(first.getUTCMonth()+delta);
  return first.toISOString().slice(0,7);
}

export function monthGrid(month:string, lessons:Lesson[]) {
  const first = month+'-01';
  const last = new Date(Date.parse(shiftMonth(month,1)+'-01T00:00:00Z')-dayMs).toISOString().slice(0,10);
  const start = Date.parse(weekDays(first)[0]);
  const end = Date.parse(weekDays(last)[6]);
  const byDate = new Map<string,Lesson[]>();
  for (const lesson of lessons) {
    if (lesson.cancelled || !lesson.start.startsWith(month)) continue;
    const date = lesson.start.slice(0,10);
    if (!byDate.has(date)) byDate.set(date,[]);
    byDate.get(date)!.push(lesson);
  }
  return Array.from({length:1+(end-start)/dayMs},(_,i)=>{
    const date = new Date(start+i*dayMs).toISOString().slice(0,10);
    return {date, sessions:(byDate.get(date) ?? []).sort((a,b)=>a.start.localeCompare(b.start))};
  });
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

// A replacement belongs to the original month, even if it takes place later.
export function monthlySchedule(lessons:Lesson[], month:string) {
  const covered = new Set(lessons.filter(l=>l.makeupFor && !l.cancelled).map(l=>l.makeupFor));
  const replaced = new Set(lessons.map(l=>l.makeupFor).filter(Boolean));
  const totals = new Map<string,{planned:number; scheduled:number; makeup:number}>();
  for (const lesson of lessons) {
    if (lesson.makeupFor || lesson.start.slice(0,7)!==month) continue;
    const total = totals.get(lesson.enrollmentId) ?? {planned:0,scheduled:0,makeup:0};
    total.planned++;
    if (covered.has(lesson.id)) {
      total.makeup++;
      total.scheduled++;
    } else if (!lesson.cancelled && !replaced.has(lesson.id)) total.scheduled++;
    totals.set(lesson.enrollmentId,total);
  }
  return totals;
}

export function calendarFile(plan:Plan, lessons:Lesson[], now:number) {
  const titles = new Map(plan.courses.map(c=>[c.id,c.title]));
  const courses = new Map(plan.enrollments.map(e=>[e.id,titles.get(e.courseId)]));
  const lines = ['BEGIN:VCALENDAR','VERSION:2.0','PRODID:-//Duy Nguyễn//Lessons//VI','CALSCALE:GREGORIAN'];
  for (const lesson of lessons) {
    if (lesson.cancelled || lessonTime(lesson.end) <= now) continue;
    lines.push('BEGIN:VEVENT','UID:'+lesson.id+'@duy-nguyen','DTSTAMP:'+stamp(now),
      'DTSTART:'+stamp(lessonTime(lesson.start)),'DTEND:'+stamp(lessonTime(lesson.end)),
      'SUMMARY:'+escapeText((lesson.makeupFor?'Học bù ':'Học ')+(courses.get(lesson.enrollmentId) ?? 'nhạc cụ')),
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
  link.download = 'duy-nguyen.ics';
  document.body.append(link);
  link.click();
  link.remove();
  window.setTimeout(()=>URL.revokeObjectURL(url),30000);
}
