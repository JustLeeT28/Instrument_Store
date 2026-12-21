import test from 'node:test';
import assert from 'node:assert/strict';
import { calendarFile, inVietnam, weekDays } from '../src/services/calendar.ts';

test('Vietnam midnight and Monday to Sunday across New Year',()=>{
  assert.equal(inVietnam(Date.parse('2026-12-31T17:00:00Z')), '2027-01-01');
  const days = weekDays('2027-01-03');
  assert.equal(days[0],'2026-12-28');
  assert.equal(days[6],'2027-01-03');
  assert.equal(weekDays(days[0],1)[0],'2027-01-04');
  assert.equal(weekDays(days[0],-1)[0],'2026-12-21');
});

test('calendar exports upcoming lessons in UTC without contact data, cancellations or past lessons',()=>{
  const plan = {courses:[{id:'c',title:'Violin'}],enrollments:[{id:'e',courseId:'c',email:'private@example.org'}]};
  const lesson = {id:'one',enrollmentId:'e',start:'2027-01-02T01:00:00',end:'2027-01-02T02:00:00',
    room:'Phòng 1, A; B\nEND:VEVENT',teacher:'Đỗ '.repeat(25)};
  const file = calendarFile(plan,[lesson,{...lesson,id:'two',cancelled:true},
    {...lesson,id:'three',start:'2026-12-01T10:00:00',end:'2026-12-01T11:00:00'}],Date.parse('2027-01-01T00:00:00Z'));
  assert.equal(file.match(/BEGIN:VEVENT/g).length,1);
  assert.ok(file.includes('DTSTART:20270101T180000Z\r\nDTEND:20270101T190000Z'));
  assert.ok(file.includes('SUMMARY:Học Violin'));
  assert.ok(file.includes('LOCATION:Phòng 1\\, A\\; B\\nEND:VEVENT'));
  assert.ok(file.replace(/\r\n /g,'').includes(lesson.teacher));
  assert.ok(!file.includes('private@example.org'));
  assert.ok(file.split('\r\n').every(line=>Buffer.byteLength(line)<=75));
});
