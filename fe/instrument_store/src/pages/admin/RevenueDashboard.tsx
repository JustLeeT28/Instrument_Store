import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { fetchRevenueStats, type RevenueStats, type DailyRevenue } from '../../services/adminRevenue';
import { inVietnam } from '../../services/calendar';
import { StoreIcon } from '../../components/StoreIcon';
import './RevenueDashboard.css';

const money = (n:number) => n.toLocaleString('vi-VN',{style:'currency',currency:'VND',maximumFractionDigits:0});
const num = (n:number) => n.toLocaleString('vi-VN',{maximumFractionDigits:1});
const date = (iso:string) => iso.split('-').reverse().join('/');
const compact = new Intl.NumberFormat('vi-VN',{notation:'compact',maximumFractionDigits:1});

function range(days:number) {
  const now = Date.now();
  return {startDate:inVietnam(now-(days-1)*86400000),endDate:inVietnam(now)};
}

function Metric({label,value,prior,currency=false}:{label:string;value:number;prior:number;currency?:boolean}) {
  const change = prior ? (value-prior)*100/prior : 0;
  return <article className="rv-card rv-metric">
    <span>{label}</span>
    <strong>{currency?money(value):num(value)}</strong>
    <div>{prior>0 && <b data-trend={Math.sign(change)}>{change>0?'+':''}{num(change)}%</b>}
      Kỳ trước {currency?money(prior):num(prior)}</div>
  </article>;
}

function periods(days:DailyRevenue[]) {
  const step = Math.ceil(days.length/31);
  const groups = [];
  for (let i=0;i<days.length;i+=step) {
    const part = days.slice(i,i+step);
    const start = part[0].date;
    const end = part[part.length-1].date;
    groups.push({
      label:date(start)+(start===end?'':' – '+date(end)),
      tick:date(start).slice(0,5),
      revenue:part.reduce((n,d)=>n+d.revenue,0),
      placed:part.reduce((n,d)=>n+d.placed,0),
    });
  }
  return groups;
}

function Chart({stats}:{stats:RevenueStats}) {
  const [field,choose] = useState<'revenue'|'placed'>('revenue');
  const [selected,select] = useState<number>();
  const groups = periods(stats.dailyRevenue);
  const peak = Math.max(...groups.map(g=>g[field]));
  const active = selected ?? groups.findIndex(g=>g[field]===peak);
  const point = groups[active];
  const cap = field==='placed' ? Math.max(4,Math.ceil(peak/4)*4) : Math.max(1,peak);
  const ticks = Math.max(1,Math.ceil(groups.length/4));
  return <section className="rv-card rv-chart">
    <div className="rv-line">
      <h2>Diễn biến bán hàng</h2>
      <div className="rv-switch">
        <button aria-pressed={field==='revenue'} onClick={()=>{choose('revenue');select(undefined);}}>Doanh thu</button>
        <button aria-pressed={field==='placed'} onClick={()=>{choose('placed');select(undefined);}}>Đơn đặt</button>
      </div>
    </div>
    {peak>0 ? <>
      <div className="rv-point" aria-live="polite">
        <span>{point.label}</span><strong>{money(point.revenue)}</strong><span>{num(point.placed)} đơn đặt</span>
      </div>
      <div className="rv-plot">
        {[4,3,2,1,0].map(n=><div className="rv-axis" style={{bottom:n*25+'%'}} key={n}>
          <span>{compact.format(cap*n/4)}</span></div>)}
        <div className="rv-bars">
          {groups.map((g,i)=><button key={g.label} aria-pressed={i===active}
            aria-label={g.label+' · '+money(g.revenue)+' · '+g.placed+' đơn đặt'}
            onMouseEnter={()=>select(i)} onFocus={()=>select(i)} onClick={()=>select(i)}>
            <span style={{height:Math.max(1,g[field]*100/cap)+'%'}}/>
            {i%ticks===0 && <small>{g.tick}</small>}
          </button>)}
        </div>
      </div>
      <p>Mỗi cột gồm tối đa {Math.ceil(stats.dailyRevenue.length/31)} ngày. Chọn cột để xem chi tiết.</p>
    </> : <p className="rv-empty">{field==='revenue'?'Chưa có doanh thu':'Chưa có đơn đặt'} trong kỳ này.</p>}
    <details><summary>Chi tiết theo ngày</summary>
      <div className="rv-scroll"><table><thead><tr><th>Ngày</th><th>Đơn đặt</th><th>Đơn tính thu</th><th>Doanh thu</th></tr></thead>
        <tbody>{stats.dailyRevenue.map(d=><tr key={d.date}><td>{date(d.date)}</td><td>{d.placed}</td>
          <td>{d.orders}</td><td>{money(d.revenue)}</td></tr>)}</tbody></table></div>
    </details>
  </section>;
}

function DashboardData({stats:s}:{stats:RevenueStats}) {
  const {previous,inventory,academy} = s;
  const courses = academy.courses;
  const total = (key:'registrations'|'lessons'|'cancelled'|'makeups')=>courses.reduce((sum,c)=>sum+c[key],0);
  return <>
    <p>Đơn tạo từ {date(s.startDate)} đến {date(s.endDate)} · So với {date(previous.startDate)} – {date(previous.endDate)}</p>
    <div className="rv-metrics">
      <Metric label="Doanh thu" value={s.totalRevenue} prior={previous.revenue} currency/>
      <Metric label="Đơn tính doanh thu" value={s.countedOrders} prior={previous.orders}/>
      <Metric label="Giá trị trung bình / đơn" value={s.averageOrderValue} prior={previous.orders?previous.revenue/previous.orders:0} currency/>
      <Metric label="Sản phẩm đã bán" value={s.soldItems} prior={previous.soldItems}/>
    </div>
    <div className="rv-grid">
      <Chart stats={s}/>
      <section className="rv-card">
        <div className="rv-line"><h2>Đơn hàng</h2><Link to="/admin/orders">Quản lý <StoreIcon name="arrow" size={16}/></Link></div>
        <strong className="rv-big">{num(s.totalOrders)} đơn</strong>
        <div className="rv-stack" aria-hidden="true">
          {s.stages.map(stage=><i key={stage.status} data-stage={stage.status} style={{flex:stage.count}}/>)}
        </div>
        {s.stages.map(stage=><div key={stage.status} className="rv-row">
          <i data-stage={stage.status}/><span>{stage.label}</span><b>{num(stage.count)}</b>
        </div>)}
        {(s.pendingRefunds>0 || s.reviewOrders>0) && <div className="rv-action">
          {s.pendingRefunds>0 && <Link to="/admin/cancellations">{s.pendingRefunds} đơn chờ hoàn tiền →</Link>}
          {s.reviewOrders>0 && <Link to="/admin/orders">{s.reviewOrders} đơn cần đối soát →</Link>}
        </div>}
      </section>
    </div>
    <section className="rv-card rv-breakdown">
      <h2>Cách tính doanh thu</h2>
      <div><span>Tiền hàng <b>{money(s.grossRevenue)}</b></span><span>− Giảm giá <b>{money(s.totalDiscount)}</b></span>
        <span>+ Phí vận chuyển <b>{money(s.shipping)}</b></span><span>= Doanh thu <b>{money(s.totalRevenue)}</b></span></div>
      <p>Chỉ gồm đơn đã thanh toán và chưa hủy. Đơn COD được tính sau khi xác nhận thu tiền, theo ngày tạo đơn.</p>
    </section>
    <div className="rv-grid rv-pair">
      <section className="rv-card">
        <h2>Sản phẩm bán chạy</h2><p>Top 5 theo số lượng · Tiền hàng trước giảm giá</p>
        {!s.topProducts.length && <p className="rv-empty">Chưa có sản phẩm bán ra.</p>}
        {s.topProducts.map((product,i)=><div key={product.productName} className="rv-row">
          <small>0{i+1}</small><span>{product.productName}</span>
          <div><b>{num(product.quantity)} chiếc</b><small>{money(product.revenue)}</small></div>
        </div>)}
      </section>
      <section className="rv-card">
        <div className="rv-line"><h2>Tồn kho hiện tại</h2><Link to="/admin/products">Sản phẩm <StoreIcon name="arrow" size={16}/></Link></div>
        <p>{inventory.products} mặt hàng · {num(inventory.available)} có thể bán · {num(inventory.reserved)} đang giữ</p>
        <div className="rv-action">{inventory.empty} hết hàng · {inventory.low} sắp hết (còn 1–3)</div>
        {inventory.alerts.map((item,i)=><div className="rv-row" key={i}><span>{item.name}</span>
          <b>{item.available?'Còn '+item.available:'Hết hàng'}</b></div>)}
        {!inventory.alerts.length && <p>Không có cảnh báo tồn kho.</p>}
      </section>
    </div>
    <section className="rv-card">
      <div className="rv-line"><h2>Học viên và lịch học</h2><Link to="/admin/academy">Quản lý lớp <StoreIcon name="arrow" size={16}/></Link></div>
      <div className="rv-class">
        <div><b>{num(academy.students)}</b>Học viên có lịch</div>
        <div><b>{num(total('registrations'))}</b>Lượt đăng ký mới</div>
        <div><b>{num(total('lessons'))}</b>Buổi theo lịch</div>
        <div><b>{num(total('makeups'))}</b>Trong đó học bù</div>
      </div>
      <div className="rv-scroll"><table><thead><tr><th>Khóa học</th><th>Đăng ký mới</th><th>Học viên có lịch</th>
        <th>Buổi theo lịch</th><th>Học bù</th><th>Đã hủy</th></tr></thead>
        <tbody>{courses.map(c=><tr key={c.title}><td>{c.title}</td><td>{c.registrations}</td><td>{c.students}</td>
          <td>{c.lessons}</td><td>{c.makeups}</td><td>{c.cancelled}</td></tr>)}</tbody>
      </table></div>
      <p>Mỗi học viên có lịch chỉ tính một lần trong tổng. Buổi học tính theo ngày diễn ra, gồm buổi bù và loại trừ buổi đã hủy.</p>
    </section>
  </>;
}

type Range = ReturnType<typeof range>;

function Report({period}:{period:Range}) {
  const [stats,setStats] = useState<RevenueStats>();
  const [error,setError] = useState('');
  useEffect(()=>{
    let live=true;
    fetchRevenueStats(period.startDate,period.endDate)
      .then(data=>{if(live) setStats(data);})
      .catch(()=>{if(live) setError('Không tải được báo cáo. Kiểm tra kết nối rồi nhấn Làm mới.');});
    return ()=>{live=false;};
  },[period]);
  if (error) return <p role="alert">{error}</p>;
  if (!stats) return <div className="rv-card rv-empty" role="status">Đang tổng hợp dữ liệu…</div>;
  return <DashboardData stats={stats}/>;
}

export function RevenueDashboard() {
  const [period,setPeriod] = useState(()=>range(30));
  const [draft,setDraft] = useState(period);
  const [revision,setRevision] = useState(0);
  const days = (Date.parse(draft.endDate)-Date.parse(draft.startDate))/86400000+1;
  const valid = days>=1 && days<=366;
  const changed = draft.startDate!==period.startDate || draft.endDate!==period.endDate;
  function apply(next:Range) {
    setDraft(next);
    setPeriod(next);
    setRevision(n=>n+1);
  }
  return <div className="rv">
    <div className="rv-line">
      <div><small>Duy Nguyễn · Quản trị</small><h1>Tổng quan</h1></div>
      <span>Giờ Việt Nam · GMT+7</span>
    </div>
    <form className="rv-filters" onSubmit={e=>{e.preventDefault();if(valid) apply(draft);}}>
      <div className="rv-switch">
        {[7,30,90].map(n=>{
          const quick = range(n);
          return <button key={n} type="button"
            aria-pressed={quick.startDate===draft.startDate && quick.endDate===draft.endDate}
            onClick={()=>apply(quick)}>{n} ngày</button>;
        })}
      </div>
      <label>Từ ngày<input type="date" required value={draft.startDate}
        onChange={e=>setDraft({...draft,startDate:e.target.value})}/></label>
      <label>Đến ngày<input type="date" required value={draft.endDate}
        onChange={e=>setDraft({...draft,endDate:e.target.value})}/></label>
      <button className="rv-apply" disabled={!valid}>{changed?'Áp dụng':'Làm mới'}</button>
    </form>
    {!valid && <p role="alert">Chọn khoảng thời gian từ 1 đến 366 ngày, ngày bắt đầu không sau ngày kết thúc.</p>}
    <Report key={revision} period={period}/>
  </div>;
}

export default RevenueDashboard;
