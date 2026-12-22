import { useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { academy } from '../services/academy';
import { StoreIcon } from './StoreIcon';

type Notice = {id:number; title:string; message:string; time:string; path:string; read:boolean};
type Inbox = {items:Notice[]; unread:number; more:boolean};
type Props = {open:boolean; toggle:(button:HTMLButtonElement)=>void; close:()=>void};
const endpoint = '/academy/notifications';
const date = new Intl.DateTimeFormat('vi-VN',{
  day:'2-digit',month:'2-digit',year:'numeric',hour:'2-digit',minute:'2-digit',timeZone:'Asia/Ho_Chi_Minh'
});

export function NotificationBell({open,toggle,close}:Props) {
  const [offset,setOffset] = useState(0);
  const [page,setPage] = useState<Inbox & {offset:number}>();
  const [error,setError] = useState('');
  const [revision,reload] = useState(0);
  const [busy,setBusy] = useState(false);
  const navigate = useNavigate();
  const start = open ? offset : 0;
  useEffect(()=>{
    let live = true;
    let request = 0;
    const refresh = async()=>{
      const current = ++request;
      try {
        const result = await academy<Inbox>(endpoint+'?offset='+start);
        if (live && current===request) {
          setPage({...result,offset:start});
          setError('');
        }
      } catch {
        if (live && current===request) setError('Chưa tải được thông báo.');
      }
    };
    const tick = ()=>{if (!document.hidden) void refresh();};
    void refresh();
    const timer = window.setInterval(tick,60000);
    window.addEventListener('focus',tick);
    window.addEventListener('academy-change',tick);
    return ()=>{
      live=false;
      window.clearInterval(timer);
      window.removeEventListener('focus',tick);
      window.removeEventListener('academy-change',tick);
    };
  },[open,start,revision]);

  async function mark(item?:Notice) {
    if (busy) return;
    const token = localStorage.getItem('token');
    setBusy(true);
    try {
      if (!item?.read) await academy(endpoint+(item?'/'+item.id+'/read':'/read-all'),'PUT');
      if (localStorage.getItem('token')!==token) return;
      reload(n=>n+1);
      if (item) {
        close();
        navigate(item.path);
      }
    } catch {
      setError('Không cập nhật được thông báo. Hãy tải lại.');
    } finally { setBusy(false); }
  }
  const count = page?.unread ?? 0;
  const current = page?.offset===start ? page : undefined;
  return <div className="mh-inbox">
    <button type="button" className="mh-action" aria-expanded={open} aria-controls={open?'mh-notices':undefined}
      aria-label={'Thông báo, '+count+' chưa đọc'} title="Thông báo"
      onClick={e=>{setOffset(0);toggle(e.currentTarget);}}>
      <StoreIcon name="bell"/>
      {count>0 && <span className="mh-count">{count>99?'99+':count}</span>}
    </button>
    {open && <section id="mh-notices" aria-label="Thông báo" className="mh-panel mh-notices">
      <div className="mh-inbox-line"><b>Thông báo</b>
        {count>0 && <button disabled={busy} onClick={()=>mark()}>Đọc tất cả</button>}
      </div>
      {error && <p role="alert">{error} <button onClick={()=>reload(n=>n+1)}>Tải lại</button></p>}
      {!error && !current && <p role="status">Đang tải…</p>}
      {!error && current?.items.length===0 && <p>{start?'Đã hết thông báo.':'Bạn chưa có thông báo.'}</p>}
      {current?.items.map(item=><button key={item.id} disabled={busy} className="mh-notice"
        data-unread={!item.read} onClick={()=>mark(item)}>
        <b>{!item.read && <span className="sr-only">Chưa đọc · </span>}{item.title}</b>
        <span>{item.message}</span>
        <time dateTime={item.time}>{date.format(new Date(item.time))}</time>
      </button>)}
      {(start>0 || current?.more) && <div className="mh-inbox-line">
        <button disabled={!start || busy} onClick={()=>setOffset(start-15)}>Mới hơn</button>
        <button disabled={!current?.more || busy} onClick={()=>setOffset(start+15)}>Cũ hơn</button>
      </div>}
    </section>}
  </div>;
}
