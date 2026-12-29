// 只使用本组织已公示的活动摘要，日期按学校所在地的本地日历处理。
const calendar=document.querySelector('#calendar');
if (calendar) {
  const title=document.querySelector('.poster h2');
  if(title && title.textContent.length>7)title.parentElement.classList.add('long');
  const events=Array.from(document.querySelectorAll('.event-data'),el=>el.dataset);
  const month=new Date(events.find(a=>a.start)?.start || Date.now());
  month.setDate(1);
  function node(tag,value){
    const el=document.createElement(tag);
    el.textContent=value;
    return el;
  }
  const local=value=>value?.slice(0,16).replace('T',' ')||'待定';
  function detail(items){
    const list=document.querySelector('#event-list');
    list.replaceChildren();
    for(const e of items){
      list.append(node('h3',e.name),node('p',local(e.start)+' 至 '+local(e.end)),node('p',(e.location||'地点待定')+' · '+e.status));
    }
    document.querySelector('#activity-info').showModal();
  }
  function draw(){
    const y=month.getFullYear(),m=month.getMonth();
    document.querySelector('#month').textContent=y+' 年 '+(m+1)+' 月';
    const prefix=y+'-'+String(m+1).padStart(2,'0');
    const schedule=document.querySelector('#schedule');
    schedule.replaceChildren();
    const matches=events.filter(e=>e.start && e.start.slice(0,7)<=prefix && (e.end||e.start).slice(0,7)>=prefix);
    for(const e of matches){
      const b=node('button',''),block=node('span','');
      b.className='entry-link schedule-row';
      block.append(node('span',e.name),node('small',e.location||'地点待定'));
      b.append(node('time',e.start.slice(5,10).replace('-','.')),block,node('span','›'));
      b.onclick=()=>detail([e]);
      schedule.append(b);
    }
    if(!matches.length) schedule.append(node('p','本月暂无活动。'));
    calendar.replaceChildren(...[...'一二三四五六日'].map(day=>node('small',day)));
    for(let k=0;k<(month.getDay()+6)%7;k++) calendar.append(node('span',''));
    const last=new Date(y,m+1,0).getDate();
    for(let k=1;k<=last;k++){
      const date=prefix+'-'+String(k).padStart(2,'0');
      const day=matches.filter(e=>e.start.slice(0,10)<=date && (e.end||e.start).slice(0,10)>=date);
      const cell=node(day.length?'button':'span',k);
      if(day.length){cell.onclick=()=>detail(day);cell.title=day.map(e=>e.name).join('、');}
      calendar.append(cell);
    }
  }
  document.querySelectorAll('[data-event]').forEach(b=>b.onclick=()=>detail([events[b.dataset.event]]));
  document.querySelector('#prev').onclick=()=>{month.setMonth(month.getMonth()-1);draw();};
  document.querySelector('#next').onclick=()=>{month.setMonth(month.getMonth()+1);draw();};
  draw();
}
