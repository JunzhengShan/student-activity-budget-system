'use strict';
const $ = id => document.getElementById(id);
const paths = {
 list:'M5 3h14v18l-3-2-4 2-4-2-3 2z M9 8h6 M9 12h6',
 monitor:'M3 18a10 10 0 1 1 18 0H3z M12 14l5-6 M7 11h.1 M12 7h.1',
 settle:'M8 5H5v16h14V5h-3 M9 3h6v4H9z M8 14l3 3 5-6',
 chart:'M3 3v18h18 M8 16v-5 M13 16V5 M18 16V8',
 history:'M3 11a9 9 0 1 1 2 7 M3 5v6h6 M12 7v5l3 2',
 bell:'M5 10a7 7 0 0 1 14 0v4l2 3H3l2-3z M10 20q2 2 4 0',
 refresh:'M20 11a8 8 0 1 0-2 7 M20 5v6h-6',
 plus:'M12 5v14 M5 12h14', close:'M6 6l12 12 M6 18L18 6',
 wallet:'M20 8V5H4v14h16v-4 M4 9h16v6h-5V9',
 spend:'M5 19L19 5 M8 5h11v11',
 coins:'M4 7a8 3 0 1 0 16 0 8 3 0 1 0-16 0v10a8 3 0 0 0 16 0V7 M4 12a8 3 0 0 0 16 0',
 alert:'M12 3L2 20h20z M12 9v4 M12 16v.2'
};
const icon = (k,size=19) => `<svg width="${size}" height="${size}" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="${paths[k]}"/></svg>`;
const pages = {list:'支出管理',monitor:'预算监控',settle:'活动结算',chart:'统计分析',history:'历史参考'};
const states = {EXECUTING:'执行中',SETTLEMENT_PENDING:'结算待审',ARCHIVED:'已归档',DRAFT:'草稿',PENDING:'待审核',RETURNED:'已退回',APPROVED:'已通过',
 NORMAL:'正常',NEAR_LIMIT:'接近上限',LIMIT_REACHED:'已用完',OVER_BUDGET:'已超支'};
const colors = ['#13a58c','#568cdc','#9878d4','#e6a648','#5b8291','#cf6e72'];
const esc = s => String(s??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
const num = v => Number(v).toLocaleString('zh-CN',{minimumFractionDigits:2,maximumFractionDigits:2});
const money = v => '¥'+num(v);
const diff = v => `<span class="${v>0?'red':'green'}">${v>0?'+':''}${num(v)}</span>`;
const badge = s => `<span class="badge ${['PENDING','SETTLEMENT_PENDING','NEAR_LIMIT','LIMIT_REACHED','RETURNED'].includes(s)?'warn':s==='OVER_BUDGET'?'bad':['ARCHIVED','DRAFT'].includes(s)?'gray':''}">${states[s]}</span>`;
const button = (action,label,id='',css='link') => `<button type="button" class="${css}" data-action="${action}" data-id="${id}">${label}</button>`;
const opts = (rows,id) => rows.map(x=>`<option value="${x.id}" ${x.id==id?'selected':''}>${esc(x.name)}</option>`).join('');
const row = (left,right) => `<div class="between">${left}${right}</div>`;
const box = (title,body,right='') => `<section class="box"><div class="boxhead between"><h2>${title}</h2>${right}</div>${body}</section>`;
const empty = msg => `<div class="empty">${msg}</div>`;
const table = (heads,rows) => `<div class="scroll"><table><thead><tr>${heads.map(h=>`<th>${h}</th>`).join('')}</tr></thead><tbody>${rows.join('')}</tbody></table></div>`;
const modal = $('modal');
let ws, activity, ledger, rounds, report, tab='list', filter='all', timeout, loading=0;
const writable = () => !ws.actor.reviewer && activity.status==='EXECUTING';
const files = id => ledger.files.filter(f=>f.expenseId===id);
const missing = () => ledger.records.filter(e=>e.status==='VALID'&&!files(e.id).length);
const addButton = () => button('add',icon('plus')+'登记支出','','primary');

async function api(url,method='GET',body) {
 const headers={'X-Funds-Request':'1'};
 if(method!=='GET') headers[document.querySelector('meta[name="csrf-header"]').content]=document.querySelector('meta[name="csrf"]').content;
 if (body && !(body instanceof FormData)) {
   headers['Content-Type']='application/json';
   body=JSON.stringify(body);
 }
 const res=await fetch('/api/'+url,{method,headers,body,cache:'no-store'});
 if(res.redirected || res.status===401) { location.assign('/login'); throw Error('请重新登录'); }
 if (res.status===413) throw Error('单个凭证不能超过 10 MB');
 const result=await res.json().catch(()=>null);
 if (!res.ok || result?.code) throw Error(result?.message||'请求失败，请刷新后重试');
 return result?.data;
}
function toast(message,error=false) {
 if(error && modal.open){ $('failure').textContent=message; return; }
 clearTimeout(timeout);
 $('toast').textContent=message;
 $('toast').className=error?'error':'';
 $('toast').hidden=false;
 timeout=setTimeout(()=>$('toast').hidden=true,3800);
}
function dialog(title,content,wide=false) {
 modal.className=wide?'wide':'';
 modal.innerHTML=row(`<h2 id="dialog-title">${esc(title)}</h2>`,button('close',icon('close'),'','icon'))+content+'<p role="alert" id="failure" class="error-text"></p>';
 if(!modal.open) modal.showModal();
 modal.querySelector('.icon').ariaLabel='关闭';
 modal.querySelector('input:not([type=file]),textarea')?.focus();
}
async function run(task,btn) {
 if(btn?.disabled) return;
 if(btn) btn.disabled=true;
 try {await task();} catch(err) {toast(err.message,true);}
 finally {if(btn) btn.disabled=false;}
}
async function done(msg) {
 modal.close();
 await load(activity.id);
 toast(msg);
}
$('refresh').innerHTML=icon('refresh');
$('refresh').onclick=()=>run(()=>load(activity?.id));

async function load(id) {
 const seq=++loading;
 const data=await api('funds/workspace');
 const a=data.activities.find(x=>x.id===id)
   ||data.activities.find(x=>data.actor.reviewer&&x.status==='SETTLEMENT_PENDING')
   ||data.activities.find(x=>x.status==='EXECUTING')||data.activities[0];
 if(seq!==loading) return;
 ws=data;
 if(!a || (id && a.id!==id)){
   $('content').innerHTML=empty('暂无可查看的已批准预算。<br><a href="/activities">返回活动管理 →</a>');
   $('title').innerHTML='';return;
 }
 const base='activities/'+a.id;
 const results=await Promise.all([api(base+'/expenses'),api(base+'/settlements'),api('reports/funds?activityId='+a.id)]);
 if(seq!==loading) return;
 activity=a;
 [ledger,rounds,report]=results;
 await display();
}
async function display() {
 const seq=++loading;
 $('current').textContent=pages[tab];
 history.replaceState(null,'','/funds?tab='+tab+'&activityId='+activity.id);
 $('nav').innerHTML=Object.entries(pages).map(([key,name])=>button('nav',icon(key)+name,key,key===tab?'active':'')).join('');
 $('title').innerHTML=`<div><div class="row"><select class="picker" id="activity" aria-label="选择活动">${opts(ws.activities,activity.id)}</select>${badge(activity.status)}</div>
   <p class="muted">${esc(activity.organization)}　 ·　 ${activity.startDate} 至 ${activity.endDate}　<a href="/activities/${activity.id}/budgets">查看活动预算 →</a></p></div>`+
   (writable()&&['list','monitor'].includes(tab)?addButton():'');
 $('activity').onchange=e=>run(()=>{filter='all';return load(+e.target.value);});
 let html='';
 if(tab==='chart'){
   $('title').innerHTML='';
   html=filters()+`<div id="result">${charts(await api('reports/funds'))}</div>`;
 }else if(tab==='history'){
   const refs=await api('activities/'+activity.id+'/budget-reference');
   html=box('同类型已结算活动',refs.map(r=>`<div class="pad"><h3>${esc(r.activities[0].name)}</h3><p class="muted">批准预算 ${money(r.total.budget)}　实支 ${money(r.total.spent)}　偏差 ${diff(r.total.variance)} 元</p>${comparison(r.categories)}</div>`).join('')||empty('暂无同类型已归档活动'));
 }else if(tab==='settle'){
   const queue=ws.actor.reviewer?await api('reviews/settlements'):[];
   html=settlement(queue);
 }else if(tab==='monitor'){
   html=metrics()+charts(report,true);
 }else{
   html=metrics()+lockMessage()+'<div class="grid">'+expenses()+categoryBox()+'</div>';
 }
 if(seq===loading) $('content').innerHTML=html;
}
function lockMessage() {
 if(activity.status==='ARCHIVED') return '<div class="notice">已归档</div>';
 if(activity.status==='SETTLEMENT_PENDING') return '<div class="notice">结算待审 · 支出和凭证已锁定</div>';
 return ws.actor.reviewer?'<div class="notice">审核视图</div>':'';
}
function metrics(){
 const e=ledger.execution, rate=e.executionRate;
 const color=e.warningLevel==='OVER_BUDGET'?'#d65445':e.warningLevel==='NORMAL'?'#17ab92':'#e69e34';
 const values=[['批准预算','wallet',e.approvedAmount],['累计支出','spend',e.actualAmount],['预算余额','coins',e.remainingAmount],['超支金额','alert',e.overrunAmount]];
 return `<section class="box"><div class="metrics">${values.map(([label,k,v],i)=>`<div class="metric"><div class="row"><span class="symbol s${i}">${icon(k,17)}</span>${label}</div><strong class="number ${i===3&&v>0?'red':''}"><span class="unit">¥</span>${num(v)}</strong></div>`).join('')}</div>
  <div class="progress"><b>预算执行率</b><div class="track"><div class="fill" style="width:${Math.min(100,+rate)}%;background:${color}"></div></div>
  <b>${rate==null?'不适用':rate+'%'}</b>${badge(e.warningLevel)}</div></section>`;
}
function expenses(){
 const rows=ledger.records.filter(e=>filter==='all'||filter===e.status||filter==='missing'&&missing().includes(e));
 const select=`<select id="filter" class="compact" aria-label="筛选支出">${[['all','全部支出'],['VALID','有效支出'],['missing','待补凭证'],['VOID','已作废']].map(([v,label])=>`<option value="${v}" ${v===filter?'selected':''}>${label}</option>`).join('')}</select>`;
 let body=table(['支出日期','类别','用途','金额（元）','凭证','操作'],rows.map(e=>{
   const count=files(e.id).length, valid=e.status==='VALID';
   return `<tr><td>${e.expenseDate}</td><td>${esc(e.category)}</td><td class="wrap">${esc(e.purpose)}${valid?'':'<br><span class="badge gray">已作废</span>'}</td>
    <td><b>${valid?num(e.amount):'<s>'+num(e.amount)+'</s>'}</b></td>
    <td>${button('files',count?count+' 份':valid?'<span class="badge warn">待补</span>':'无',e.id)}</td>
    <td>${valid&&writable()?button('edit','更正',e.id)+button('void','作废',e.id,'link red'):''}${button('audit','记录',e.id)}</td></tr>`;
 }));
 if(!rows.length) body+=`<div class="empty"><svg width="98" height="78" viewBox="0 0 98 78" aria-hidden="true">
 <ellipse cx="49" cy="70" rx="39" ry="5" fill="#edf2f7"/><rect x="18" y="16" width="45" height="52" rx="5" fill="#d7e3ec" transform="rotate(-12 40 40)"/>
 <rect x="30" y="5" width="46" height="62" rx="5" fill="#f3f8fc" stroke="#b6cbdc" stroke-width="1.5"/>
 <path d="M40 20h16M40 29h26M40 38h21M40 47h10" stroke="#aec4d5" stroke-width="4" stroke-linecap="round"/>
 <circle cx="73" cy="55" r="14" fill="#39bba4"/><path d="M67 55h12m-6-6v12" stroke="white" stroke-width="2.6" stroke-linecap="round"/></svg>
 <h3>${ledger.records.length?'没有符合条件的支出':'暂无支出记录'}</h3></div>`;
 return box('支出明细 <small>共 '+rows.length+' 笔</small>',body,select);
}
function categoryBox(){
 return `<section class="box pad">${row('<h2>分类预算</h2>',button('nav','查看监控 →','monitor'))}
 <p class="muted">实支 / 预算（元）</p>${report.categories.map((c,i)=>`<div class="chartrow">${row(`<b><i class="dot" style="background:${colors[i%6]}"></i>${esc(c.name)}</b>`,`<span>${num(c.spent)} <span class="muted">/ ${num(c.budget)}</span></span>`)}
 <div class="track"><div class="fill" style="width:${+c.budget?Math.min(c.spent/c.budget*100,100):+c.spent?100:0}%;background:${colors[i%6]}"></div></div></div>`).join('')||empty('暂无分类金额')}
 <div class="actions">${button('nav','前往活动结算','settle','')}</div></section>`;
}

function comparison(rows){
 return table(['名称','批准预算（元）','实支（元）','偏差（元）','实支占比'],rows.map(c=>
   `<tr><td>${esc(c.name)}</td><td>${num(c.budget)}</td><td>${num(c.spent)}</td><td>${diff(c.variance)}</td><td>${c.share==null?'—':c.share+'%'}</td></tr>`));
}
function filters(){
 const orgs=Array.from(new Map(ws.activities.map(a=>[a.organizationId,{id:a.organizationId,name:a.organization}])).values());
 const select=(label,key,items)=>`<label>${label}<select name="${key}"><option value="">全部${label}</option>${opts(items)}</select></label>`;
 return `<form id="reports" class="box pad filters">${select('组织','organizationId',orgs)}${select('活动','activityId',ws.activities)}${select('类别','categoryId',ws.categories)}
 <label>开始日期<input type="date" name="from"></label><label>结束日期<input type="date" name="to"></label>
 <button class="primary">查询</button>${button('reset','重置','','')}</form>`;
}
function charts(data,monitor=false){
 if(!data.activities.length) return box('查询结果',empty('没有符合条件的活动'));
 const rows=monitor?data.categories:data.activities, t=data.total;
 const max=Math.max(1,...rows.flatMap(r=>[+r.budget,+r.spent]));
 let angle=0;
 const slices=data.categories.filter(c=>c.spent>0).map(c=>{
   const start=angle;
   angle+=+c.share;
   return colors[data.categories.indexOf(c)%6]+' '+start+'% '+angle+'%';
 });
 if(angle<99.98) slices.push('#e4eaf0 '+angle+'% 100%');
 const legend=(color,name)=>`<i class="dot" style="background:${color}"></i>${esc(name)}`;
 return (monitor?'':`<div class="box pad">批准预算　<b>${money(t.budget)}</b>　　 累计支出　<b>${money(t.spent)}</b>　　 预算偏差　<b>${diff(t.variance)} 元</b></div>`)+
 `<div class="grid"><section class="box pad"><h2>${monitor?'分类':'活动'}预算与支出对比</h2><small>${legend('#92aed3','批准预算')}　${legend('#14a58e','实际支出')}（元）</small>
 ${rows.map(c=>`<div class="chartrow">${row('<b>'+esc(c.name)+'</b>',num(c.budget)+' / '+num(c.spent))}
 <div class="bar" style="width:${c.budget/max*100}%"></div><div class="bar actual" style="width:${c.spent/max*100}%"></div></div>`).join('')||empty('暂无分类明细')}</section>
 <section class="box pad"><h2>分类支出占比</h2>
 ${t.spent>0?`<div class="pie" style="background:conic-gradient(${slices.join(',')})"></div>`+data.categories.map((c,i)=>row(legend(colors[i%6],c.name),'<b>'+c.share+'%</b>')).join('')+(angle<99.98?row(legend('#e4eaf0','其他类别'),(100-angle).toFixed(2)+'%'):''):empty('当前无有效支出')}</section></div>`+
 box('分类明细',comparison(data.categories))+(!monitor?box('活动明细',comparison(data.activities)):'');
}
function settlement(queue) {
 const last=rounds[0];
 let html=queue.length?box('待审核活动',`<div class="pad row">${queue.map(r=>button('go',esc(ws.activities.find(a=>a.id===r.activityId)?.name),r.activityId,'')).join('')}</div>`):'';
 html+=lockMessage()+box('结算核对',comparison([report.total,...report.categories]),button('nav','查看支出与凭证 →','list'));
 if(writable()){
   const count=missing().length;
   const returned=rounds.find(r=>r.status==='RETURNED');
   if(returned) html+=`<div class="notice warn break">第 ${returned.versionNo} 轮退回意见　${esc(returned.opinion)}</div>`;
   html+=`<form class="box pad" id="settlement"><h2>结算申请</h2>
    <div class="entry">${!activity.ended?'活动尚未结束':count?count+' 笔有效支出待补凭证　'+button('missing','去补传'):'当前有效支出 '+ledger.records.filter(e=>e.status==='VALID').length+' 笔，无待补凭证。'}</div>
    <div class="stack"><label>结算说明<textarea name="description" maxlength="1000" placeholder="说明活动执行情况与费用核对结果">${esc(last?.description)}</textarea></label>
    ${ledger.execution.overrunAmount>0?`<label>超支说明<textarea name="overrunReason" maxlength="1000" placeholder="说明超出预算的原因">${esc(last?.overrunReason)}</textarea></label>`:''}</div>
    <div class="actions"><button value="save">保存草稿</button><button class="primary" value="submit" ${!activity.ended||count?'disabled':''}>提交结算</button></div></form>`;
 }
 return html+box('结算记录',rounds.length?table(['轮次','提交时间','实支（元）','状态','操作'],rounds.map(r=>`<tr><td>第 ${r.versionNo} 轮</td><td>${r.submittedAt||'—'}</td><td>${r.actualAmount??'—'}</td><td>${badge(r.status)}</td>
 <td>${button('detail',r.status==='PENDING'&&ws.actor.reviewer?'审核结算':'查看详情',r.id)}</td></tr>`)):empty('暂无结算记录'));
}
function links(rows,where,allow=false) {
 return rows.map(f=>`<div class="entry"><a href="/api/${where}/attachments/${f.id}">${esc(f.originalName)}</a> ${allow?button('remove','移除',f.id,'link red'):''}</div>`).join('');
}
async function detail(id) {
 const {round:r,records}=await api('settlements/'+id);
 const review=ws.actor.reviewer&&r.status==='PENDING';
 dialog('第 '+r.versionNo+' 轮结算',badge(r.status)+`<div class="entry"><p>结算说明　${esc(r.description)||'—'}</p>
   ${r.overrunReason?'<p>超支说明　'+esc(r.overrunReason)+'</p>':''}
   ${r.reviewer?`<p>审核意见　${esc(r.opinion)||'无'}</p><small>${esc(r.reviewer)}　${r.reviewedAt}</small>`:''}</div>`+
   (r.submittedAt?`<div class="entry">批准预算 ${money(r.approvedAmount)}　实支 ${money(r.actualAmount)}　偏差 ${diff(r.variance)} 元</div>`+
    table(['支出日期','类别','用途','金额（元）','当轮凭证'],records.map(e=>`<tr><td>${e.expenseDate}</td><td>${esc(e.category)}</td><td class="wrap">${esc(e.purpose)}</td><td>${num(e.amount)}</td><td class="wrap">${links(e.files,'settlements/'+id)||'—'}</td></tr>`)):'')+
   (review?`<form id="review" data-id="${id}" data-version="${r.version}"><label>审核意见<textarea name="opinion" maxlength="1000" placeholder="退回时需说明原因"></textarea></label>
    <div class="actions"><button value="RETURNED">退回修改</button><button class="primary" value="APPROVED">通过并归档</button></div></form>`:''),true);
}
function edit(e) {
 const now=new Date();
 const today=new Date(now-now.getTimezoneOffset()*60000).toISOString().slice(0,10);
 dialog(e?'更正支出':'登记支出',`<form class="stack" id="expense" data-id="${e?.id||''}">
  <div class="two"><label>支出类别<select name="categoryId" required><option value="">请选择</option>${opts(ws.categories.filter(c=>c.enabled),e?.categoryId)}</select></label>
  <label>支出日期<input type="date" name="expenseDate" required value="${e?.expenseDate||today}"></label></div>
  <label>支出金额（元）<input type="number" name="amount" min="0.01" max="9999999999.99" step="0.01" required placeholder="0.00" value="${e?.amount||''}"></label>
  <label>支出用途<input name="purpose" maxlength="500" required placeholder="例如，展板及相纸采购" value="${esc(e?.purpose)}"></label>
  ${e?'':`<label>上传凭证<input type="file" name="file" accept=".jpg,.jpeg,.png,.pdf"><small>PDF、JPEG 或 PNG，单份不超过 10 MB</small></label>`}
  <div class="actions">${button('close','取消','','')}<button class="primary">${e?'保存更正':'确认登记'}</button></div></form>`);
}
function vouchers(e) {
 const allow=writable()&&e.status==='VALID';
 dialog('支出凭证',`<p class="break">${esc(e.purpose)}　${money(e.amount)}</p>
 <div id="vouchers" data-id="${e.id}">${links(files(e.id),'expenses/'+e.id,allow)||empty('尚未上传凭证')}</div>
 ${allow?`<form id="upload" data-id="${e.id}"><label>补传凭证 · PDF、JPEG 或 PNG，单份不超过 10 MB<input type="file" name="file" required accept=".jpg,.jpeg,.png,.pdf"></label><div class="actions"><button class="primary">上传凭证</button></div></form>`:''}`);
}
async function audit(e) {
 const records=await api('expenses/'+e.id+'/history');
 const names={CREATE:'登记支出',EDIT:'更正支出',VOID:'作废支出',UPLOAD:'上传凭证',REMOVE:'移除凭证'};
 function summary(value){
   if(!value) return '';
   const r=JSON.parse(value);
   return esc(r.amount?[r.expenseDate,r.category,r.purpose,money(r.amount)].join(' · '):r.originalName||r.name);
 }
 dialog('操作记录',records.map(r=>`<div class="entry"><b>${names[r.action]}</b>　${esc(r.operator)}　<small>${r.time}</small>
 <p>${summary(r.beforeData)}${r.action==='EDIT'?' → ':''}${r.action==='VOID'?'':summary(r.afterData)}</p>${esc(r.reason)}</div>`).join('')||empty('暂无操作记录'));
}

document.addEventListener('change',event=>{
 if(event.target.id==='filter'){filter=event.target.value;run(display);}
});
document.addEventListener('click',event=>{
 const btn=event.target.closest('[data-action]');
 if(!btn) return;
 const {action,id}=btn.dataset;
 const e=ledger?.records.find(x=>x.id==id);
 run(async()=>{
   switch(action){
    case 'close': modal.close(); break;
    case 'nav': tab=id; await display();break;
    case 'go': modal.close();tab='settle';await load(+id);break;
    case 'reset': await display();break;
    case 'missing': filter='missing';tab='list';await display();break;
    case 'add': edit();break;
    case 'edit': edit(e);break;
    case 'audit': await audit(e);break;
    case 'files': vouchers(e);break;
    case 'detail': await detail(id);break;
    case 'remove':
      if(confirm('移除此凭证？已提交的结算快照仍会保留。')){
        await api('expenses/'+$('vouchers').dataset.id+'/attachments/'+id,'DELETE');
        await done('凭证已移除');
      }
      break;
    case 'void':
      dialog('作废支出',`<form id="void" data-id="${id}"><p class="break">${esc(e.purpose)}　${money(e.amount)}</p>
       <label>作废原因<textarea name="reason" required maxlength="1000"></textarea></label>
       <div class="actions">${button('close','取消','','')}<button class="danger">确认作废</button></div></form>`);
   }
 },btn);
});
async function upload(id,file){
 if(file.size>10*1024*1024) throw Error('凭证大小超过 10 MB');
 const body=new FormData();
 body.set('file',file);
 await api('expenses/'+id+'/attachments','POST',body);
}
document.addEventListener('submit',event=>{
 event.preventDefault();
 const form=event.target;
 const id=form.dataset.id, data=Object.fromEntries(new FormData(form)), choice=event.submitter?.value;
 const e=ledger.records.find(x=>x.id==id);
 run(async()=>{
  switch(form.id){
    case 'expense': {
      const file=data.file;
      delete data.file;
      data.categoryId=+data.categoryId;
      const result=id?await api('expenses/'+id,'PATCH',{...data,version:e.version}):await api('activities/'+activity.id+'/expenses','POST',data);
      filter='all';
      if(file?.name){
        try {await upload(result.id,file);}
        catch(err){await done('支出已登记，凭证未上传。'+err.message+'，请稍后补传。');return;}
      }
      await done(id?'支出已更正':'支出已登记');
      break;
    }
    case 'upload': await upload(id,data.file);await done('凭证已上传');break;
    case 'void': await api('expenses/'+id+'/void','POST',{...data,version:e.version});await done('支出已作废，预算已更新');break;
    case 'reports': {
      const query=new URLSearchParams(Object.entries(data).filter(([,value])=>value));
      $('result').innerHTML=charts(await api('reports/funds?'+query));break;
    }
    case 'settlement': {
      if(choice==='submit'&&!confirm('确认提交结算？审核期间将锁定支出和凭证。')) return;
      let draft=rounds.find(r=>r.status==='DRAFT')||await api('activities/'+activity.id+'/settlements/draft','POST');
      draft=await api('settlements/'+draft.id+'/draft','PUT',{...data,version:draft.version});
      rounds=[draft,...rounds.filter(r=>r.id!==draft.id)];
      if(choice==='submit') await api('settlements/'+draft.id+'/submit','POST',{version:draft.version});
      await done(choice==='submit'?'结算已提交，等待审核':'草稿已保存');break;
    }
    case 'review': {
      if(choice==='RETURNED'&&!data.opinion.trim()) throw Error('请填写退回意见');
      if(!confirm(choice==='APPROVED'?'确认通过？归档后经费记录将只读。':'确认退回给负责人修改？')) return;
      await api('settlements/'+id+'/review','POST',{...data,result:choice,version:+form.dataset.version});
      await done(choice==='APPROVED'?'结算已通过，活动已归档':'已退回修改');break;
    }
  }
 },event.submitter);
});
const navigation=new URLSearchParams(location.search);
if(Object.hasOwn(pages,navigation.get('tab'))) tab=navigation.get('tab');
run(()=>load(Number(navigation.get('activityId'))));
