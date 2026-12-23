import { downloadCalendar, inVietnam, lessonTime, monthlySchedule, weekDays, monthGrid, shiftMonth } from '../services/calendar';
import { useEffect, useRef, useState, type FormEvent, type ReactNode } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import { academy, createTeacher, dayLabel, type Course, type Enrollment, type Lesson, type Teacher, type Room, type Plan } from '../services/academy';
import { isAuthenticated } from '../services/auth';
import { StoreIcon } from '../components/StoreIcon';
import './Academy.css';

function useData<T>(path:string, enabled=true) {
  const [data,setData] = useState<T>();
  const [error,setError] = useState('');
  const [version,reload] = useState(0);
  useEffect(() => {
    if (!enabled) return;
    let live = true;
    academy<T>(path).then(value => {
      if (live) { setData(value); setError(''); }
    }).catch(() => { if (live) setError('Chưa tải được dữ liệu. Vui lòng thử lại.'); });
    return () => { live = false; };
  }, [path,version,enabled]);
  const refresh = () => reload(v => v + 1);
  const status = error ? <p role="alert">{error} <button onClick={refresh}>Tải lại</button></p>
    : !data ? <p role="status">Đang tải…</p> : null;
  return {data,refresh,status};
}

function useAction() {
  const [busy,setBusy] = useState(false);
  const [error,setError] = useState('');
  async function run(action:()=>Promise<void>) {
    if (busy) return;
    setBusy(true);
    setError('');
    try { await action(); }
    catch (err) { setError(err instanceof Error && !(err instanceof TypeError) ? err.message : 'Không thể xử lý dữ liệu. Vui lòng thử lại.'); }
    finally { setBusy(false); }
  }
  return {busy,run,warning:error && <p role="alert">{error}</p>};
}

export function Courses() {
  const {data,status} = useData<Course[]>('/courses');
  const signedIn = isAuthenticated();
  const {data:plan} = useData<Plan>('/academy/me',signedIn);
  const [params,setParams] = useSearchParams();
  const selected = params.get('course');
  const {busy,run,warning} = useAction();
  const navigate = useNavigate();
  return <div className="academy">
    <div className="ac-heading">
      <div><small>Duy Nguyễn · Lớp cá nhân</small><h1>Khóa học nhạc cụ</h1></div>
      <Link to="/schedule"><StoreIcon name="calendar" /> Lịch học của tôi</Link>
    </div>
    <p>Chọn nhạc cụ và gửi khung giờ bạn có thể học. Cửa hàng sẽ xếp lịch và cập nhật trong mục Lịch học.</p>
    {status}
    {data?.length === 0 && <p>Hiện chưa có khóa mở đăng ký.</p>}
    <div className="ac-grid">
      {data?.map((course,i) => <article key={course.id} className="ac-course">
        <div className="ac-art" aria-hidden="true">
          <span>{course.title.slice(0,1)}</span>
          <svg width="100%" height="100%" viewBox="0 0 320 144" preserveAspectRatio="none" fill="none">
            {Array.from({length:12},(_,j) => <path key={j} stroke="currentColor"
              d={`M-10 ${54+j*7} C80 ${-25+j*11} 185 ${200-j*9} 330 ${15+j*5}`} />)}
          </svg>
          <b>0{i+1}</b>
        </div>
        <div className="ac-content">
          <h2>{course.title}</h2><p>{course.description}</p>
          {signedIn && plan?.enrollments.some(e=>e.courseId===course.id) ?
            <Link className="ac-registered" to="/schedule">Đã đăng ký · Xem lịch <StoreIcon name="arrow" size={17}/></Link>
            : selected === course.id && signedIn ?
            <form onSubmit={event => {
              event.preventDefault();
              const availability = new FormData(event.currentTarget).get('availability');
              run(async () => {
                await academy('/academy/enrollments','POST',{courseId:course.id,availability});
                navigate('/schedule');
              });
            }}>
              <label>Khung giờ bạn có thể học
                <textarea name="availability" required maxLength={400} placeholder="Ví dụ, tối thứ Ba và thứ Năm sau 18h" />
              </label>
              {warning}
              <button className="ac-primary" disabled={busy}>Gửi đăng ký</button>
              <button type="button" disabled={busy} onClick={() => setParams({})}>Đóng</button>
            </form>
            : <button className="ac-primary" disabled={busy} onClick={() => {
              if (!isAuthenticated()) navigate('/login',{state:{from:{pathname:'/courses',search:'?course='+course.id}}});
              else setParams({course:course.id});
            }}>Đăng ký học <StoreIcon name="arrow" size={17}/></button>}
        </div>
      </article>)}
    </div>
  </div>;
}

function title(plan:Plan, enrollment:Enrollment) {
  return plan.courses.find(c => c.id === enrollment.courseId)?.title;
}
function student(e:Enrollment) {
  return e.name ? e.name + ' · ' + e.email : e.email;
}
function useClock() {
  const [now,setNow] = useState(Date.now);
  useEffect(() => {
    const timer = window.setInterval(() => setNow(Date.now()),30000);
    return () => window.clearInterval(timer);
  },[]);
  return now;
}

function Availability({entry,course,refresh,admin=false}:{admin?:boolean;entry:Enrollment;course?:string;refresh:()=>void}) {
  const [editing,setEditing] = useState(false);
  const [saved,setSaved] = useState(false);
  const {busy,run,warning} = useAction();
  if (!editing) return <div>
    <button onClick={()=>{setEditing(true);setSaved(false);}}>Sửa giờ rảnh</button>
    {saved && <p role="status">Đã cập nhật giờ rảnh.</p>}
  </div>;
  return <form className="ac-availability" onSubmit={event=>{
    event.preventDefault();
    const availability = new FormData(event.currentTarget).get('availability');
    run(async ()=>{
      await academy((admin?'/admin':'')+'/academy/enrollments/'+entry.id+'/availability','PUT',{
        availability, previous:entry.availability
      });
      setEditing(false);
      setSaved(true);
      refresh();
    });
  }}>
    <label>Giờ rảnh học {course}
      <textarea autoFocus name="availability" required maxLength={400} defaultValue={entry.availability}/>
    </label>
    <p>Các buổi đã xếp vẫn giữ nguyên. Giờ rảnh mới áp dụng khi admin xếp thêm buổi.</p>
    {warning}
    <button disabled={busy} className="ac-primary">Lưu giờ rảnh</button>
    <button type="button" disabled={busy} onClick={()=>setEditing(false)}>Đóng</button>
  </form>;
}

const shortDate = (day:string) => day.slice(8,10)+'/'+day.slice(5,7);
function WeekPicker({today,anchor,choose,date,select,lessons}:{
  today:string; anchor:string; choose:(value:string)=>void; date:string; select:(value:string)=>void; lessons:Lesson[];
}) {
  const days = weekDays(anchor);
  const counts = new Map<string,number>();
  for (const lesson of lessons) {
    const day = lesson.start.slice(0,10);
    counts.set(day,(counts.get(day) ?? 0)+1);
  }
  return <div className="ac-week">
    <div className="ac-week-nav">
      <button aria-label="Tuần trước" onClick={()=>choose(weekDays(anchor,-1)[0])}>‹</button>
      <b aria-live="polite">{shortDate(days[0])} – {shortDate(days[6])}/{days[6].slice(0,4)}</b>
      <button aria-label="Tuần sau" onClick={()=>choose(weekDays(anchor,1)[0])}>›</button>
      <button onClick={()=>choose(today)}>Tuần này</button>
    </div>
    <div className="ac-days">
      {days.map((day,i)=><button key={day} aria-pressed={date===day} aria-current={today===day?'date':undefined}
        aria-label={shortDate(day)+', '+(counts.get(day) ?? 0)+' buổi'}
        onClick={()=>select(date===day?'':day)}>
        <span>{i===6?'CN':'T'+(i+2)}</span>
        <b>{day.slice(8,10)}</b>
        <span>{counts.has(day) ? counts.get(day)+' buổi' : '–'}</span>
      </button>)}
    </div>
    {date && <button onClick={()=>select('')}>Xem cả tuần</button>}
  </div>;
}

type Controls = {makeup:(lesson:Lesson)=>void; edit:(lesson:Lesson)=>void; cancel:(lesson:Lesson)=>void};
type Change = Plan['changes'][number];
const changeLabels = {
  PENDING:'Chờ duyệt', APPROVED:'Đã duyệt', REJECTED:'Đã từ chối',
  WITHDRAWN:'Đã rút', SUPERSEDED:'Lịch gốc đã thay đổi', EXPIRED:'Đã hết hạn'
};

function changeStatus(item:Change, now:number) {
  if (item.status==='PENDING' && Math.min(lessonTime(item.original),lessonTime(item.proposed))<=now) return 'EXPIRED';
  return item.status;
}

function changeTime(value:string) {
  return value.slice(11,16)+' · '+dayLabel(value);
}

const minutes = Array.from({length:60},(_,i)=>String(i).padStart(2,'0'));
const hours = minutes.slice(0,24);

function LessonClock({start}:{start?:string}) {
  return <div className="ac-clock" role="group" aria-label="Giờ bắt đầu theo giờ Việt Nam">
    <span>Bắt đầu (giờ Việt Nam)</span>
    <div>
      <select name="hour" aria-label="Giờ" required defaultValue={start?.slice(11,13) ?? ''}>
        <option disabled value="">Giờ</option>
        {hours.map(h=><option key={h}>{h}</option>)}
      </select>
      <b aria-hidden="true">:</b>
      <select name="minute" aria-label="Phút" required defaultValue={start?.slice(14,16) ?? '00'}>
        {minutes.map(m=><option key={m}>{m}</option>)}
      </select>
    </div>
  </div>;
}

function lessonStart(fields:FormData, date=fields.get('date')) {
  return date+'T'+fields.get('hour')+':'+fields.get('minute');
}

function ProposalForm({lesson,refresh}:{lesson:Lesson;refresh:()=>void}) {
  const [open,setOpen] = useState(false);
  const {busy,run,warning} = useAction();
  if (!open) return <button onClick={()=>setOpen(true)}>Xin đổi lịch</button>;
  return <form className="ac-change-form" onSubmit={event=>{
    event.preventDefault();
    const fields = new FormData(event.currentTarget);
    run(async ()=>{
      await academy('/academy/lessons/'+lesson.id+'/changes','POST',{
        original:lesson.start, proposed:lessonStart(fields), reason:fields.get('reason')
      });
      setOpen(false);
      refresh();
    });
  }}>
    <p>Lịch cũ vẫn có hiệu lực đến khi được duyệt. Giáo viên, phòng và thời lượng giữ nguyên.</p>
    <label>Ngày học mới<input type="date" name="date" required autoFocus/></label>
    <LessonClock/>
    <label>Lý do xin đổi
      <textarea name="reason" maxLength={400} required placeholder="Ví dụ, trùng giờ thi ở trường"/>
    </label>
    {warning}
    <button className="ac-primary" disabled={busy}>Gửi yêu cầu</button>
    <button type="button" disabled={busy} onClick={()=>setOpen(false)}>Đóng</button>
  </form>;
}

type ChangeProps = {plan:Plan;refresh:()=>void;admin?:boolean;filter?:string};
function ChangeRow({item,lesson,entry,course,admin,refresh,now}:{
  item:Change;lesson:Lesson;entry:Enrollment;course?:string;admin:boolean;refresh:()=>void;now:number;
}) {
  const [reject,setReject] = useState(false);
  const {busy,run,warning} = useAction();
  const status = changeStatus(item,now);
  function decide(approve:boolean,response?:string) {
    run(async ()=>{
      if (admin) await academy('/admin/academy/changes/'+item.id+'/review','POST',{approve,response});
      else await academy('/academy/changes/'+item.id+'/withdraw','POST');
      refresh();
    });
  }
  return <article className="ac-row ac-change">
    <div className="ac-grow">
      <div className="ac-change-head"><b>{course}</b><strong>{changeLabels[status]}</strong></div>
      {admin && <p>{student(entry)}</p>}
      <p>Giáo viên {lesson.teacher} · {lesson.room}</p>
      <div className="ac-times"><span>{changeTime(item.original)}</span><StoreIcon name="arrow" size={16}/>
        <b>{changeTime(item.proposed)}</b></div>
      <p>Lý do · {item.reason}</p>
      {item.response && <p>Phản hồi · {item.response}</p>}
    </div>
    {status==='PENDING' && <div className="ac-decide">
      {admin ? reject ? <form onSubmit={event=>{
        event.preventDefault();
        decide(false,String(new FormData(event.currentTarget).get('response')));
      }}>
        <label>Lý do từ chối<textarea name="response" autoFocus required maxLength={400}/></label>
        <button disabled={busy} className="ac-primary">Xác nhận từ chối</button>
        <button type="button" disabled={busy} onClick={()=>setReject(false)}>Quay lại</button>
      </form> : <>
        <button className="ac-primary" disabled={busy} onClick={()=>{
          if (window.confirm('Đổi buổi '+course+' sang '+changeTime(item.proposed)+'?')) decide(true);
        }}>Duyệt đổi lịch</button>
        <button disabled={busy} onClick={()=>setReject(true)}>Từ chối</button>
      </> : <button disabled={busy} onClick={()=>{
        if (window.confirm('Rút yêu cầu đổi lịch này?')) decide(false);
      }}>Rút yêu cầu</button>}
      {warning}
    </div>}
  </article>;
}

function Changes({plan,refresh,admin=false,filter=''}:ChangeProps) {
  const now = useClock();
  const lessons = new Map(plan.lessons.map(l=>[l.id,l]));
  const entries = new Map(plan.enrollments.map(e=>[e.id,e]));
  const pending: React.ReactElement[] = [];
  const history: React.ReactElement[] = [];
  for (const item of plan.changes ?? []) {
    const lesson = lessons.get(item.lessonId);
    if (!lesson) continue;
    const entry = entries.get(lesson.enrollmentId);
    if (!entry) continue;
    const course = title(plan,entry);
    if (filter && ![student(entry),course,lesson.teacher,lesson.room].join(' ').toLowerCase().includes(filter)) continue;
    const target = changeStatus(item,now)==='PENDING' ? pending : history;
    target.push(<ChangeRow key={item.id} {...{item,lesson,entry,course,admin,refresh,now}}/>);
  }
  if (!admin && !pending.length && !history.length) return null;
  return <section className="ac-changes">
    <h2>Yêu cầu đổi lịch</h2>
    {pending.length ? pending : <p>Không có yêu cầu đang chờ.</p>}
    {history.length>0 && <details open={admin || history.length<=3}>
      <summary>Lịch sử xử lý ({history.length})</summary>{history}
    </details>}
  </section>;
}

function MonthlySchedule({plan,filter='',admin=false}:{plan:Plan;filter?:string;admin?:boolean}) {
  const [month,setMonth] = useState(()=>inVietnam(Date.now()).slice(0,7));
  const totals = monthlySchedule(plan.lessons,month);
  const entries = plan.enrollments.filter(e=>totals.has(e.id) &&
    [student(e),title(plan,e)].join(' ').toLowerCase().includes(filter));
  return <details className="ac-month">
    <summary>Số buổi theo tháng</summary>
    <label>Tháng của buổi gốc<input type="month" value={month} onChange={e=>setMonth(e.target.value)}/></label>
    <p className="ac-hint">Buổi bù thay cho buổi gốc, kể cả khi học sang tháng sau. Số liệu dựa trên lịch đã xếp.</p>
    {!entries.length && <p>Chưa có buổi học phù hợp trong tháng này.</p>}
    {entries.map(entry=>{
      const total=totals.get(entry.id)!;
      return <div className="ac-row" key={entry.id}>
        <div className="ac-grow"><b>{title(plan,entry)}</b>{admin && <p>{student(entry)}</p>}</div>
        <span>{total.scheduled}/{total.planned} buổi có lịch · {total.makeup} buổi bù</span>
        {total.planned>total.scheduled && <strong>Còn thiếu {total.planned-total.scheduled} buổi</strong>}
      </div>;
    })}
  </details>;
}

function Agenda({plan,controls,filter='',refresh}:{plan:Plan; controls?:Controls; filter?:string; refresh:()=>void}) {
  const [params] = useSearchParams();
  const [tab,setTab] = useState(controls && params.get('view')==='makeup'?'Chờ xếp bù':'Sắp tới');
  const [date,setDate] = useState('');
  const [anchor,setAnchor] = useState('');
  const now = useClock();
  const today = inVietnam(now);
  const entries = new Map(plan.enrollments.map(e=>[e.id,e]));
  const week = weekDays(anchor || today);
  const weekly = tab==='Theo tuần';
  const pendingIds = new Set((plan.changes ?? []).filter(c=>changeStatus(c,now)==='PENDING').map(c=>c.lessonId));
  const byId = new Map(plan.lessons.map(l=>[l.id,l]));
  const replacements = new Map(plan.lessons.filter(l=>l.makeupFor && !l.cancelled).map(l=>[l.makeupFor,l]));
  const replaced = new Set(plan.lessons.map(l=>l.makeupFor).filter(Boolean));
  const matching = plan.lessons.filter(l => {
    const e = entries.get(l.enrollmentId);
    if (!e) return false;
    if (filter && ![student(e),title(plan,e),l.teacher,l.room].join(' ').toLowerCase().includes(filter)) return false;
    if (weekly) return !l.cancelled && week.includes(l.start.slice(0,10));
    if (tab === 'Chờ xếp bù') return !l.makeupFor && !replacements.has(l.id) && (l.cancelled || replaced.has(l.id));
    if (tab === 'Đã hủy') return l.cancelled;
    return !l.cancelled && (lessonTime(l.end)>now) === (tab==='Sắp tới');
  });
  const list = matching.filter(l => !date || l.start.startsWith(date));
  if (tab==='Đã qua' || tab==='Đã hủy') list.reverse();
  const downloadable = !controls && list.some(l=>!l.cancelled && lessonTime(l.end)>now);
  return <section>
    <MonthlySchedule plan={plan} admin={!!controls} filter={filter}/>
    <div className="ac-line">
      <div className="ac-tabs">{['Sắp tới','Theo tuần','Đã qua','Đã hủy',...(controls?['Chờ xếp bù']:[])].map(t =>
        <button key={t} aria-pressed={t===tab} onClick={()=>{setTab(t);setDate('');}}>{t}</button>)}</div>
      <div><input aria-label="Lọc theo ngày học" type="date" value={date} onChange={e=>{
        setDate(e.target.value);
        if (weekly && e.target.value) setAnchor(e.target.value);
      }}/>
        {date && !weekly && <button onClick={()=>setDate('')}>Tất cả ngày</button>}</div>
    </div>
    {weekly && <WeekPicker today={today} anchor={anchor || today} choose={value=>{setAnchor(value);setDate('');}}
      date={date} select={setDate} lessons={matching}/>}
    <div className="ac-export">
      <p>Giờ Việt Nam (GMT+7) · {list.length} buổi</p>
      {downloadable && <button onClick={()=>downloadCalendar(plan,list)}>
        <StoreIcon name="calendar" size={18}/> Tải lịch (.ics)
      </button>}
    </div>
    {downloadable && <p className="ac-hint">Tệp chỉ gồm các buổi đang học và sắp tới trong danh sách này. Khi lịch thay đổi, bạn cần tải lại.</p>}
    {list.length===0 && <p className="ac-empty">Không có buổi học trong mục này.</p>}
    {list.map((lesson,i)=>{
      const entry = entries.get(lesson.enrollmentId)!;
      const original = lesson.makeupFor ? byId.get(lesson.makeupFor) : undefined;
      const replacement = replacements.get(lesson.id);
      const canMakeup = !lesson.makeupFor && !replacement && (lesson.cancelled || lessonTime(lesson.end)<=now);
      const day = lesson.start.slice(0,10);
      return <div key={lesson.id}>
        {day !== list[i-1]?.start.slice(0,10) && <h3>{dayLabel(lesson.start)}</h3>}
        <article className="ac-row">
          <strong>{lesson.start.slice(11,16)} – {lesson.end.slice(11,16)}
            {lesson.end.slice(0,10)!==day && ' (+1 ngày)'}</strong>
          <div className="ac-grow">
            <b>{title(plan,entry)}</b>{controls && <p>{student(entry)}</p>}
            <p>Giáo viên {lesson.teacher} · {lesson.room}</p>
            {original && <strong>Học bù cho {dayLabel(original.start)} · {original.start.slice(11,16)}</strong>}
            {replacement && <strong>Lịch bù · {dayLabel(replacement.start)} · {replacement.start.slice(11,16)}</strong>}
            {canMakeup && (lesson.cancelled || replaced.has(lesson.id)) && <strong>Chờ xếp bù</strong>}
          </div>
          {controls && canMakeup && <button className="ac-primary" onClick={()=>controls.makeup(lesson)}>Xếp học bù</button>}
          {lesson.cancelled ? <span>Đã hủy</span> : lessonTime(lesson.start)<=now ?
            lessonTime(lesson.end)>now && <span>Đang học</span> : controls ? <div>
              {pendingIds.has(lesson.id) && <strong>Đang xin đổi lịch</strong>}
              <button onClick={()=>controls.edit(lesson)}>Đổi lịch</button>
              <button onClick={()=>controls.cancel(lesson)}>Hủy buổi</button>
            </div> : pendingIds.has(lesson.id) ? <strong>Đang chờ duyệt đổi lịch</strong>
              : <ProposalForm lesson={lesson} refresh={refresh}/>}
        </article>
      </div>;
    })}
  </section>;
}

export function MySchedule() {
  const {data,refresh,status} = useData<Plan>('/academy/me');
  const now = useClock();
  return <div className="academy">
    <div className="ac-heading"><div><small>Duy Nguyễn</small><h1>Lịch học của tôi</h1></div>
      <Link to="/courses">Xem khóa học <StoreIcon name="arrow" size={18}/></Link></div>
    {status}
    {data && <>
      <div className="ac-line"><h2>Khóa đã đăng ký</h2><button onClick={refresh}>Cập nhật lịch</button></div>
      {!data.enrollments.length && <p>Bạn chưa đăng ký khóa học nào.</p>}
      {data.enrollments.map(e=>{
        const count = data.lessons.filter(l=>l.enrollmentId===e.id && !l.cancelled && lessonTime(l.end)>now).length;
        return <div key={e.id} className="ac-row"><div className="ac-grow"><b>{title(data,e)}</b>
          <p>Giờ rảnh · {e.availability}</p></div><strong>{count ? count+' buổi sắp tới' : 'Chờ xếp lịch'}</strong>
          <Availability entry={e} course={title(data,e)} refresh={refresh}/></div>;
      })}
      <Changes plan={data} refresh={refresh}/>
      <Agenda plan={data} refresh={refresh}/>
    </>}
  </div>;
}

type DirectoryEditor = {type:'teacher'; teacher?:Teacher} | {type:'room'; room?:Room} | {type:'register'};

function DirectoryForm({editor,plan,close,saved}:{
  editor:DirectoryEditor; plan:Plan; close:()=>void; saved:()=>void
}) {
  const {busy,run,warning} = useAction();
  const teacher = editor.type==='teacher' ? editor.teacher : undefined;
  const room = editor.type==='room' ? editor.room : undefined;
  const [active,setActive] = useState(teacher?.active ?? room?.active ?? true);
  const [published,setPublished] = useState(teacher?.published ?? false);
  function submit(event:FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const fields = new FormData(event.currentTarget);
    const name = fields.get('name');
    run(async()=>{
      if (editor.type==='teacher') {
        const input = {
          name:String(name),active,published,specialty:String(fields.get('specialty')),photo:String(fields.get('photo')),
          experience:Number(fields.get('experience')),credentials:String(fields.get('credentials')),bio:String(fields.get('bio'))
        };
        if (teacher) await academy('/admin/academy/teachers/'+teacher.id,'PUT',input);
        else await createTeacher(input,plan.teachers);
      } else if (editor.type==='room') {
        await academy('/admin/academy/rooms'+(room?'/'+room.id:''),room?'PUT':'POST',{
          name,active,capacity:Number(fields.get('capacity'))
        });
      } else {
        await academy('/admin/academy/enrollments','POST',Object.fromEntries(fields));
      }
      saved();
    });
  }
  return <form className="ac-editor" aria-busy={busy} onSubmit={submit}>
    {editor.type==='register' ? <>
      <h2 id="ac-editor-title">Thêm học viên vào lớp</h2>
      <label>Email tài khoản học viên<input type="email" name="email" required maxLength={254}/></label>
      <label>Khóa học<select name="courseId" required defaultValue="">
        <option value="" disabled>Chọn khóa đang mở</option>
        {plan.courses.filter(c=>c.accepting).map(c=><option key={c.id} value={c.id}>{c.title}</option>)}
      </select></label>
      <label>Giờ rảnh học viên đề xuất<textarea required maxLength={400} name="availability"/></label>
    </> : <>
      {editor.type==='teacher' ? <>
        <h2 id="ac-editor-title">{teacher?'Sửa hồ sơ giáo viên':'Thêm giáo viên'}</h2>
        <div className="ac-fields">
          <label>Họ tên hiển thị<input name="name" required maxLength={100} defaultValue={teacher?.name}/></label>
          <label>Chuyên môn<input name="specialty" required={published} maxLength={160} placeholder="Guitar, Piano…" defaultValue={teacher?.specialty}/></label>
          <label>Số năm kinh nghiệm<input name="experience" type="number" required min="0" max="100" defaultValue={teacher?.experience ?? 0}/></label>
          <label>Đường dẫn ảnh đại diện<input type="url" name="photo" maxLength={1000} placeholder="https://…" defaultValue={teacher?.photo}/></label>
        </div>
        <label>Bằng cấp và thành tích<textarea name="credentials" maxLength={500} defaultValue={teacher?.credentials}/></label>
        <label>Giới thiệu<textarea name="bio" maxLength={1200} defaultValue={teacher?.bio}/></label>
        <label><input type="checkbox" checked={published} disabled={!active} onChange={e=>setPublished(e.target.checked)}/> Hiển thị hồ sơ trên trang chủ</label>
      </> : <>
        <h2 id="ac-editor-title">{room?'Sửa phòng học':'Thêm phòng học'}</h2>
        <label>Tên phòng<input name="name" required maxLength={100} defaultValue={room?.name}/></label>
        <label>Sức chứa (người)<input type="number" name="capacity" required min="1" defaultValue={room?.capacity ?? ''}/></label>
      </>}
      <label><input type="checkbox" checked={active} onChange={e=>{
        setActive(e.target.checked);
        if (!e.target.checked) setPublished(false);
      }}/> {editor.type==='teacher'?'Đang giảng dạy':'Đang sử dụng'}</label>
      {!active && <p>Không thể xếp lịch mới. Các buổi đã xếp vẫn giữ nguyên, hãy kiểm tra lại lịch sắp tới.</p>}
    </>}
    {warning}
    <button className="ac-primary" disabled={busy}>{busy?'Đang lưu…':'Lưu thay đổi'}</button>
    <button type="button" disabled={busy} onClick={close}>Quay lại</button>
  </form>;
}

type Editor = {type:'course'; course?:Course} | {type:'lesson'; entry:Enrollment; lesson?:Lesson; original?:Lesson}
  | {type:'day'; date:string; preferred?:string};

function EditorForm({editor,close,saved,plan}:{plan:Plan;editor:Editor;close:()=>void;saved:()=>void}) {
  const {busy,run,warning} = useAction();
  const course = editor.type==='course' ? editor.course : undefined;
  const lesson = editor.type==='lesson' ? editor.lesson : undefined;
  const original = editor.type==='lesson' ? editor.original : undefined;
  const source = lesson ?? original;
  const [selected,setSelected] = useState(editor.type==='day' ? editor.preferred ?? '' : '');
  const entry = editor.type==='lesson' ? editor.entry : plan.enrollments.find(e=>e.id===selected);
  const teachers = plan.teachers.filter(t=>t.active);
  const rooms = plan.rooms.filter(r=>r.active);
  const duration = source ? (lessonTime(source.end)-lessonTime(source.start))/60000 : 60;
  function submit(event:FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const fields = new FormData(event.currentTarget);
    run(async () => {
      if (editor.type==='course') {
        await academy('/admin/academy/courses'+(course ? '/'+course.id : ''),course?'PUT':'POST',{
          title:fields.get('title'),description:fields.get('description'),accepting:fields.has('accepting')
        });
      } else {
        const suffix = original ? '/'+original.id+'/makeup' : lesson ? '/'+lesson.id : '';
        await academy('/admin/academy/lessons'+suffix,lesson?'PUT':'POST',{
          enrollmentId:entry?.id,start:lessonStart(fields,editor.type==='day' ? editor.date : undefined),minutes:Number(fields.get('minutes')),
          weeks:source ? 1 : Number(fields.get('weeks')),teacherId:Number(fields.get('teacherId')),roomId:Number(fields.get('roomId'))
        });
      }
      saved();
    });
  }
  return <form className="ac-editor" aria-busy={busy} onSubmit={submit}>
    {editor.type==='course' ? <>
      <h2 id="ac-editor-title">{course?'Sửa khóa học':'Thêm khóa học'}</h2>
      <label>Tên khóa học<input autoFocus name="title" required maxLength={100} defaultValue={course?.title}/></label>
      <label>Nội dung<textarea name="description" required maxLength={800} defaultValue={course?.description}/></label>
      <label><input type="checkbox" name="accepting" defaultChecked={course?.accepting ?? true}/> Mở đăng ký</label>
    </> : <>
      {editor.type==='day' ? <label>Học viên · Lớp
        <select required value={selected} onChange={e=>setSelected(e.target.value)}>
          <option value="" disabled>Chọn học viên đã vào lớp</option>
          {plan.enrollments.map(e=><option key={e.id} value={e.id}>{student(e)} · {title(plan,e)}</option>)}
        </select>
      </label> : <><h2>{original?'Xếp lịch học bù':'Đổi lịch buổi học'}</h2><b>{student(editor.entry)}</b></>}
      {original && <p>Thay cho buổi {dayLabel(original.start)} lúc {original.start.slice(11,16)}. Buổi bù được tính vào tháng của buổi gốc.</p>}
      {entry && <p>Giờ rảnh · {entry.availability}</p>}
      {(!teachers.length || !rooms.length) &&
        <p role="alert">Hãy thêm giáo viên và phòng đang hoạt động ở mục Giáo viên và Phòng học trước khi xếp lịch.</p>}
      <div className="ac-fields">
        {editor.type!=='day' && <label>Ngày học<input type="date" name="date" required defaultValue={lesson?.start.slice(0,10)}/></label>}
        <LessonClock start={lesson?.start}/>
        <label>Thời lượng (phút)<input type="number" name="minutes" min="15" max="240" required defaultValue={duration}/></label>
        <label>Giáo viên<select required name="teacherId" defaultValue={teachers.find(t=>t.id===source?.teacherId)?.id ?? (teachers.length===1?teachers[0].id:'')}>
          <option value="" disabled>Chọn giáo viên</option>
          {teachers.map(t=><option key={t.id} value={t.id}>{t.name} {t.specialty && '· '+t.specialty}</option>)}
        </select></label>
        <label>Phòng học<select required name="roomId" defaultValue={rooms.find(r=>r.id===source?.roomId)?.id ?? (rooms.length===1?rooms[0].id:'')}>
          <option value="" disabled>Chọn phòng</option>
          {rooms.map(r=><option key={r.id} value={r.id}>{r.name} {r.capacity && '· '+r.capacity+' người'}</option>)}
        </select></label>
        {!source && <label>Số buổi, mỗi tuần một buổi<input type="number" name="weeks" min="1" max="52" required defaultValue="1"/></label>}
      </div>
    </>}
    {warning}
    <button className="ac-primary" disabled={busy}>{editor.type==='day' ? (busy?'Đang lưu…':'Xác nhận') : 'Lưu thay đổi'}</button>
    <button type="button" onClick={close} disabled={busy}>Quay lại</button>
  </form>;
}

function AcademyDialog({children,close,labelId}:{children:ReactNode;close:()=>void;labelId:string}) {
  const dialog = useRef<HTMLDialogElement>(null);
  const startedOutside = useRef(false);
  useEffect(()=>{
    const el = dialog.current!;
    el.showModal();
    return ()=>el.close();
  },[]);
  function dismiss() {
    if (!dialog.current?.querySelector('form[aria-busy="true"]')) close();
  }
  return <dialog ref={dialog} className="ac-day-dialog" aria-labelledby={labelId}
    onCancel={event=>{event.preventDefault();dismiss();}}
    onPointerDown={event=>{startedOutside.current=event.target===event.currentTarget;}}
    onClick={event=>{if (startedOutside.current && event.target===event.currentTarget) dismiss();}}>
    <div className="ac-dialog-body">{children}</div>
  </dialog>;
}

function LessonDay({plan,date,today,sessions,preferred,close,saved,register}:{
  plan:Plan; date:string; today:string; sessions:Lesson[]; preferred?:string;
  close:()=>void; saved:()=>void; register:()=>void
}) {
  return <AcademyDialog close={close} labelId="lesson-date">
    <small>{date<today?'Lịch học':'Xếp lịch học'}</small>
    <h2 id="lesson-date">{dayLabel(date+'T00:00')}</h2>
    {sessions.map(l=>{
      const e = plan.enrollments.find(item=>item.id===l.enrollmentId);
      return <div className="ac-day-session" key={l.id}>
        <strong>{l.start.slice(11,16)} – {l.end.slice(11,16)}</strong>
        <div>{e && <b>{e.name || e.email} · {title(plan,e)}</b>}<div>{l.teacher} · {l.room}</div></div>
      </div>;
    })}
    {date<today ? <>
      {!sessions.length && <p>Ngày này không có buổi học.</p>}
      <button onClick={close}>Đóng</button>
    </> : !plan.enrollments.length ? <>
      <p>Hãy thêm học viên vào lớp trước khi xếp lịch.</p>
      <button className="ac-primary" onClick={register}>+ Thêm học viên vào lớp</button>
      <button onClick={close}>Quay lại</button>
    </> : <EditorForm plan={plan} editor={{type:'day',date,preferred}} close={close} saved={saved}/>}
  </AcademyDialog>;
}

function LessonMonth({plan,today,month,setMonth,date,setDate,preferred,register,saved}:{
  plan:Plan; today:string; month:string; setMonth:(month:string)=>void;
  date:string; setDate:(date:string)=>void; preferred?:string; register:()=>void; saved:()=>void
}) {
  const cells = monthGrid(month,plan.lessons);
  const roster = new Map(plan.enrollments.map(e=>[e.id,e]));
  const selected = cells.find(cell=>cell.date===date);
  const entry = preferred && roster.get(preferred);
  return <section>
    <div className="ac-line ac-month-bar">
      <div className="ac-tabs">
        <button aria-label="Tháng trước" onClick={()=>setMonth(shiftMonth(month,-1))}>‹</button>
        <h2 aria-live="polite">Tháng {Number(month.slice(5))}/{month.slice(0,4)}</h2>
        <button aria-label="Tháng sau" onClick={()=>setMonth(shiftMonth(month,1))}>›</button>
        <button onClick={()=>setMonth(today.slice(0,7))}>Hôm nay</button>
      </div>
      <button className="ac-primary" onClick={register}>+ Thêm học viên vào lớp</button>
    </div>
    <p>{entry ? 'Chọn ngày cho '+student(entry)+' · '+title(plan,entry) : 'Chọn một ngày để xem hoặc thêm buổi học.'}</p>
    <div className="ac-month-grid">
      {['T2','T3','T4','T5','T6','T7','CN'].map(d=><span key={d}>{d}</span>)}
      {cells.map(({date:day,sessions})=>!day.startsWith(month)?<div key={day}/>:
        <button key={day} className="ac-date" data-past={day<today} aria-current={day===today?'date':undefined}
          onClick={()=>setDate(day)}>
          <time dateTime={day} aria-label={dayLabel(day+'T00:00')}>{Number(day.slice(-2))}</time>
          {sessions.map(l=>{
            const e = roster.get(l.enrollmentId);
            const name = e?.name || e?.email || 'Học viên';
            return <span className="ac-session" key={l.id} title={name+' · '+l.teacher+' · '+l.room}>
              <b>{l.start.slice(11,16)}</b> <span>{name}</span>
            </span>;
          })}
        </button>)}
    </div>
    {selected && <LessonDay plan={plan} today={today} date={date} sessions={selected.sessions}
      preferred={preferred} register={register} saved={saved} close={()=>setDate('')}/>}
  </section>;
}

export function AcademyAdmin() {
  const {data:plan,status,refresh} = useData<Plan>('/admin/academy');
  const [params] = useSearchParams();
  const view = params.get('view');
  const [tab,setTab] = useState(view==='changes'?'Đổi lịch':view==='makeup'?'Danh sách buổi học':'Lịch học');
  const [month,setMonth] = useState(()=>inVietnam(Date.now()).slice(0,7));
  const [date,setDate] = useState('');
  const [preferred,setPreferred] = useState<string>();
  const [editor,setEditor] = useState<Exclude<Editor,{type:'day'}>|DirectoryEditor>();
  const [search,setSearch] = useState('');
  const [notice,setNotice] = useState('');
  const {busy,run,warning} = useAction();
  const now = useClock();
  const filter = search.trim().toLowerCase();
  function saved() {
    setNotice(editor?.type==='register'?'Đã thêm học viên vào lớp.':date?'Đã xếp lịch ngày '+dayLabel(date+'T00:00')+'.':'Đã lưu thay đổi.');
    if (editor?.type!=='register') setDate('');
    setPreferred(undefined);
    setEditor(undefined);
    refresh();
  }
  if (!plan) return <div className="academy">{status}</div>;
  const upcoming = new Set(plan.lessons.filter(l=>!l.cancelled && lessonTime(l.end)>now).map(l=>l.enrollmentId));
  const entries = plan.enrollments.filter(e=>[student(e),title(plan,e)].join(' ').toLowerCase().includes(filter))
    .sort((a,b)=>Number(upcoming.has(a.id))-Number(upcoming.has(b.id)));
  const adding = editor && (editor.type==='register' || (editor.type==='course' && !editor.course)
    || (editor.type==='teacher' && !editor.teacher) || (editor.type==='room' && !editor.room));
  const closeEditor = ()=>setEditor(undefined);
  const form = editor && <>
      {editor.type==='lesson' && <h3>{title(plan,editor.entry)}</h3>}
      {editor.type==='lesson' || editor.type==='course'
        ? <EditorForm editor={editor} plan={plan} close={closeEditor} saved={saved}/>
        : <DirectoryForm editor={editor} plan={plan} close={closeEditor} saved={saved}/>}
  </>;
  return <div className="academy ac-admin">
    <h1>Khóa học &amp; lịch học</h1>
    {status}
    {editor && !adding ? form : <>
      <div className="ac-line">
        <div className="ac-tabs">{['Học viên','Lịch học','Danh sách buổi học','Đổi lịch','Khóa học','Giáo viên','Phòng học'].map(t=>
          <button key={t} aria-pressed={tab===t} onClick={()=>{setTab(t);setSearch('');setNotice('');setPreferred(undefined);}}>{t}
            {t==='Đổi lịch' && ' ('+(plan.changes ?? []).filter(c=>changeStatus(c,now)==='PENDING').length+')'}
          </button>)}</div>
        <button onClick={refresh}>Tải lại</button>
      </div>
      {notice && <p role="status">{notice}</p>}{warning}
      {tab==='Lịch học' && <LessonMonth plan={plan} today={inVietnam(now)} month={month} setMonth={value=>{setMonth(value);setNotice('');}}
        date={date} setDate={setDate} preferred={preferred} register={()=>setEditor({type:'register'})} saved={saved}/>}
      {tab!=='Khóa học' && tab!=='Lịch học' && <input type="search" aria-label="Tìm kiếm" className="ac-search" value={search}
        onChange={e=>setSearch(e.target.value)} placeholder={tab==='Giáo viên'?'Tên hoặc chuyên môn':tab==='Phòng học'?'Tên phòng':tab==='Học viên'?'Tên, email hoặc khóa học':'Học viên, khóa, giáo viên hoặc phòng'}/>}
      {tab==='Khóa học' && <>
        <button className="ac-primary" onClick={()=>setEditor({type:'course'})}>+ Thêm khóa học</button>
        {plan.courses.map(course=><div className="ac-row" key={course.id}>
          <div className="ac-grow"><b>{course.title}</b><p>{course.description}</p></div>
          <strong>{course.accepting?'Mở đăng ký':'Đã đóng'}</strong>
          <button onClick={()=>setEditor({type:'course',course})}>Chỉnh sửa</button>
        </div>)}
      </>}
      {tab==='Giáo viên' && <>
        <button className="ac-primary" onClick={()=>setEditor({type:'teacher'})}>+ Thêm giáo viên</button>
        {plan.teachers.filter(t=>(t.name+' '+t.specialty).toLowerCase().includes(filter)).map(teacher=>
          <div className="ac-row" key={teacher.id}>
            <div className="ac-grow"><b>{teacher.name}</b><p>{teacher.specialty || 'Chưa cập nhật chuyên môn'}</p></div>
            <strong>{!teacher.active?'Ngừng dạy':teacher.published?'Hiện trên trang chủ':'Đang dạy · Ẩn hồ sơ'}</strong>
            <button onClick={()=>setEditor({type:'teacher',teacher})}>Sửa hồ sơ</button>
          </div>)}
      </>}
      {tab==='Phòng học' && <>
        <button className="ac-primary" onClick={()=>setEditor({type:'room'})}>+ Thêm phòng</button>
        {plan.rooms.filter(r=>r.name.toLowerCase().includes(filter)).map(room=>
          <div className="ac-row" key={room.id}>
            <div className="ac-grow"><b>{room.name}</b><p>{room.capacity?room.capacity+' người':'Chưa cập nhật sức chứa'}</p></div>
            <strong>{room.active?'Đang sử dụng':'Tạm ngừng'}</strong>
            <button onClick={()=>setEditor({type:'room',room})}>Chỉnh sửa</button>
          </div>)}
      </>}
      {tab==='Học viên' && <>
        <button className="ac-primary" onClick={()=>setEditor({type:'register'})}>+ Thêm học viên vào lớp</button>
        {!entries.length && <p className="ac-empty">Chưa có đăng ký phù hợp.</p>}
        {entries.map(entry=><div key={entry.id} className="ac-row">
          <div className="ac-grow"><strong>{title(plan,entry)} · {upcoming.has(entry.id)?'Đã có lịch':'Chờ xếp lịch'}</strong>
            <div>{student(entry)}</div><p>Giờ rảnh · {entry.availability}</p></div>
          <Availability admin entry={entry} course={title(plan,entry)} refresh={refresh}/>
          <button onClick={()=>{setPreferred(entry.id);setTab('Lịch học');setNotice('');setSearch('');}}>Xếp lịch</button>
        </div>)}
      </>}
      {tab==='Đổi lịch' && <Changes plan={plan} admin refresh={refresh} filter={filter}/>}
      {tab==='Danh sách buổi học' && <Agenda plan={plan} refresh={refresh} filter={filter} controls={{
        makeup:original=>setEditor({type:'lesson',entry:plan.enrollments.find(e=>e.id===original.enrollmentId)!,original}),
        edit:lesson=>setEditor({type:'lesson',entry:plan.enrollments.find(e=>e.id===lesson.enrollmentId)!,lesson}),
        cancel:lesson=>{
          if (!busy && window.confirm('Hủy buổi học lúc '+lesson.start.slice(11,16)+' ngày '+dayLabel(lesson.start)+'?')) {
            run(async ()=>{ await academy('/admin/academy/lessons/'+lesson.id,'DELETE'); saved(); });
          }
        }
      }}/>}
      {adding && <AcademyDialog close={closeEditor} labelId="ac-editor-title">{form}</AcademyDialog>}
    </>}
  </div>;
}
