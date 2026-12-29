'use strict';
const $ = id => document.getElementById(id);
const paths = {
 refresh:'M20 11a8 8 0 1 0-2 7 M20 5v6h-6',
 plus:'M12 5v14 M5 12h14', close:'M6 6l12 12 M6 18L18 6',
 wallet:'M20 8V5H4v14h16v-4 M4 9h16v6h-5V9',
 spend:'M5 19L19 5 M8 5h11v11',
 coins:'M4 7a8 3 0 1 0 16 0 8 3 0 1 0-16 0v10a8 3 0 0 0 16 0V7 M4 12a8 3 0 0 0 16 0',
 alert:'M12 3L2 20h20z M12 9v4 M12 16v.2'
};
const icon = (k,size=19) => `<svg width="${size}" height="${size}" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="${paths[k]}"/></svg>`;
const pages = {list:'支出管理',settle:'活动结算',chart:'统计分析'};
const states = {VOID:'已作废',EXECUTING:'执行中',SETTLEMENT_PENDING:'结算待审',ARCHIVED:'已归档',DRAFT:'草稿',PENDING:'待审核',RETURNED:'已退回',APPROVED:'已通过',
 NORMAL:'正常',NEAR_LIMIT:'接近上限',LIMIT_REACHED:'已用完',OVER_BUDGET:'已超支'};
const colors = ['#286858','#b97842','#557b89','#d3ad69','#977764','#6e9671'];
const esc = s => String(s??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
const num = v => Number(v).toLocaleString('zh-CN',{minimumFractionDigits:2,maximumFractionDigits:2});
const money = v => '¥'+num(v);
const diff = v => `<span class="${v>0?'red':'green'}">${v>0?'+':''}${num(v)}</span>`;
const badge = s => `<span class="badge ${['PENDING','SETTLEMENT_PENDING','NEAR_LIMIT','LIMIT_REACHED','RETURNED'].includes(s)?'warn':s==='OVER_BUDGET'?'bad':['ARCHIVED','DRAFT','VOID'].includes(s)?'gray':''}">${states[s]}</span>`;
const button = (action,label,id='',css='link') => `<button type="button" class="${css}" data-action="${action}" data-id="${id}">${label}</button>`;
const opts = (rows,id) => rows.map(x=>`<option value="${x.id}" ${x.id==id?'selected':''}>${esc(x.name)}</option>`).join('');
const row = (left,right) => `<div class="between">${left}${right}</div>`;
const box = (title,body,right='') => `<section class="box"><div class="boxhead between"><h2>${title}</h2>${right}</div>${body}</section>`;
const empty = msg => `<div class="empty">${msg}</div>`;
const table = (heads,rows) => `<div class="scroll"><table><thead><tr>${heads.map(h=>`<th>${h}</th>`).join('')}</tr></thead><tbody>${rows.join('')}</tbody></table></div>`;
const modal = $('modal');
let ws, activity, ledger, rounds, report, tab='list', filter='all', category='', keyword='', timeout, loading=0;
const writable = () => !ws.actor.reviewer && activity.status==='EXECUTING';
const files = id => ledger.files.filter(f=>f.expenseId===id);
const editable = e => writable() && ['DRAFT','RETURNED'].includes(e.status);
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
 // Keep the old row inaccessible until its version has been refreshed.
 const content=$('content');
 content.inert=true;
 try {await load(activity.id);}
 finally {content.inert=false;modal.close();}
 toast(msg);
}
$('refresh').innerHTML=icon('refresh');
$('refresh').onclick=()=>run(()=>load(activity?.id));

async function load(id) {
 const seq=++loading;
 const data=await api('funds/workspace');
 data.pending=data.actor.reviewer?await api('reviews/expenses'):[];
 pages.list=data.actor.reviewer?'经费记录':'支出管理';
 pages.settle=data.actor.reviewer?'结算审核':'活动结算';
 const a=data.activities.find(x=>x.id===id)
   ||data.activities.find(x=>tab==='list'&&data.pending.includes(x.id))
   ||data.activities.find(x=>data.actor.reviewer&&x.status==='SETTLEMENT_PENDING')
   ||data.activities.find(x=>x.status==='EXECUTING')||data.activities[0];
 if(seq!==loading) return;
 ws=data;
 $('current').textContent=pages[tab];
 document.title=pages[tab]+' - 活动经费管理';
 if(!a || (id && a.id!==id)){
   $('content').innerHTML=empty('暂无可查看的已批准预算。<br><a href="/activities">返回活动管理 →</a>');
   activity=null;$('title').innerHTML='';$('page-action').innerHTML='';return;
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
 const section=tab==='list'?'funds':tab;
 history.replaceState(null,'','/funds?tab='+tab+'&activityId='+activity.id);
 document.querySelectorAll('.mast nav a').forEach(a=>{
   if(a.dataset.section===section)a.setAttribute('aria-current','page');
   else a.removeAttribute('aria-current');
   if(['funds','settle','chart'].includes(a.dataset.section)){
     const url=new URL(a.href);
     url.searchParams.set('activityId',activity.id);
     a.href=url;
   }
 });
 $('page-action').innerHTML=tab==='chart'?button('history','历史参考','',''):
   tab==='list'&&writable()?addButton():'';
 $('title').innerHTML=tab==='chart'?'':`<div class="row"><select class="picker" id="activity" aria-label="选择活动">${opts(ws.activities,activity.id)}</select>${badge(activity.status)}
   <p class="muted">${esc(activity.organization)}　·　${activity.startDate} 至 ${activity.endDate}　<a href="/activities/${activity.id}/budgets">查看活动预算 →</a></p></div>`;
 if($('activity')) $('activity').onchange=e=>run(()=>{resetFilters();return load(+e.target.value);});
 let html='';
 if(tab==='chart'){
   html=filters()+`<div id="result">${charts(await api('reports/funds'))}</div>`;
 }else if(tab==='settle'){
   const queue=ws.actor.reviewer?await api('reviews/settlements'):[];
   html=settlement(queue);
 }else{
   const queue=ws.activities.filter(x=>ws.pending.includes(x.id));
   const inbox=queue.length?box('有待审支出的活动',`<div class="pad row">${queue.map(x=>button('pending',esc(x.name),x.id,'')).join('')}</div>`):'';
   html=inbox+metrics()+lockMessage()+expenses();
 }
 if(seq!==loading)return;
 $('content').innerHTML=html;
 if(tab==='list'){
   renderRows();
   $('filter').onchange=e=>{filter=e.target.value;renderRows();};
   $('expense-category').onchange=e=>{category=e.target.value;renderRows();};
   $('expense-search').oninput=e=>{keyword=e.target.value;renderRows();};
 }
}
function showHistory(){
 const id=Number($('reports').elements.activityId.value)||activity.id;
 dialog('历史参考',`<label>参考活动<select id="reference">${opts(ws.activities,id)}</select></label>
   <div id="reference-list" aria-live="polite"></div>`,true);
 const picker=$('reference'),list=$('reference-list');
 async function update(){
   const value=picker.value;
   list.textContent='正在读取同类型活动…';
   const refs=await api('activities/'+value+'/budget-reference');
   if(value!==picker.value)return;
   list.innerHTML=refs.map(r=>`<div class="entry"><h3>${esc(r.activities[0].name)}</h3><p class="muted">批准预算 ${money(r.total.budget)}　实支 ${money(r.total.spent)}　偏差 ${diff(r.total.variance)} 元</p>${comparison(r.categories)}</div>`).join('')||empty('暂无同类型已归档活动');
 }
 picker.onchange=()=>run(update);
 return update();
}
function lockMessage() {
 if(activity.status==='ARCHIVED') return '<div class="notice">已归档</div>';
 if(activity.status==='SETTLEMENT_PENDING') return '<div class="notice">结算待审 · 支出和凭证已锁定</div>';
 return '';
}
function metrics(){
 const e=ledger.execution, rate=e.executionRate;
 const color=e.warningLevel==='OVER_BUDGET'?'#d65445':e.warningLevel==='NORMAL'?'#17ab92':'#e69e34';
 const values=[['批准预算','wallet',e.approvedAmount],['累计支出','spend',e.actualAmount],['预算余额','coins',e.remainingAmount],['超支金额','alert',e.overrunAmount]];
 return `<section class="box"><div class="metrics">${values.map(([label,k,v],i)=>`<div class="metric"><div class="row"><span class="symbol s${i}">${icon(k,17)}</span>${label}</div><strong class="number ${i===3&&v>0?'red':''}"><span class="unit">¥</span>${num(v)}</strong></div>`).join('')}</div>
  <div class="progress"><b>预算执行率</b><div class="track"><div class="fill" style="width:${Math.min(100,+rate)}%;background:${color}"></div></div>
  <b>${rate==null?'不适用':rate+'%'}</b>${badge(e.warningLevel)}</div>
  ${e.pendingAmount>0?`<div class="progress">待审核 ${money(e.pendingAmount)}　预计可用余额 ${money(e.projectedRemaining)}　预计执行率 ${e.projectedRate==null?'不适用':e.projectedRate+'%'} ${e.projectedOverrun>0?'预计超支 '+money(e.projectedOverrun):badge(e.projectedLevel)}</div>`:''}
  <details class="budget-details" id="monitor"><summary>预算监控与分类明细</summary>${charts(report,true)}</details></section>`;
}
function resetFilters(){
 filter='all';category='';keyword='';
}
function expenses(){
 const categories=Array.from(new Map(ledger.records.map(e=>[e.categoryId,{id:e.categoryId,name:e.category}])).values());
 const controls=`<div class="expense-filters">
 <select id="expense-category" class="compact" aria-label="筛选类别"><option value="">全部类别</option>${opts(categories,category)}</select>
 <select id="filter" class="compact" aria-label="筛选支出">${[['all','全部状态'],['DRAFT','草稿'],['PENDING','待审核'],['RETURNED','已退回'],['APPROVED','已通过'],['missing','待补凭证'],['VOID','已作废']].map(([v,label])=>`<option value="${v}" ${v===filter?'selected':''}>${label}</option>`).join('')}</select>
 <input id="expense-search" type="search" aria-label="搜索用途" placeholder="搜索用途" value="${esc(keyword)}"></div>`;
 return `<section class="box"><div class="boxhead between"><h2>支出明细 <small id="expense-count"></small></h2>${controls}</div>
 <div id="expense-rows"></div></section>`;
}
function renderRows(){
 const query=keyword.trim().toLowerCase();
 const rows=ledger.records.filter(e=>
   (filter==='all'||filter===e.status||filter==='missing'&&!['VOID','APPROVED'].includes(e.status)&&!files(e.id).length)
   && (!category||String(e.categoryId)===category)
   && (!query||e.purpose.toLowerCase().includes(query)));
 $('expense-count').textContent='共 '+rows.length+' 笔';
 let body=table(['支出日期','类别','用途','金额（元）','凭证','操作'],rows.map(e=>{
   const count=files(e.id).length, valid=e.status!=='VOID';
   const actions=[];
   if(editable(e)){
     if(count) actions.push(button('send','提交审核',e.id));
     else actions.push(button('files','补传凭证',e.id));
     actions.push(button('edit','更正',e.id),button('void','作废',e.id,'link red'));
   }
   if(writable()&&e.status==='APPROVED') actions.push(button('reopen','发起更正',e.id));
   if(ws.actor.reviewer&&e.status==='PENDING') actions.push(button('reviewExpense','审核支出',e.id));
   actions.push(button('audit','记录',e.id));
   return `<tr><td>${e.expenseDate}</td><td>${esc(e.category)}</td><td class="wrap">${esc(e.purpose)}<br>${badge(e.status)}
    ${e.opinion&&['APPROVED','RETURNED'].includes(e.status)?'<br>'+esc(e.opinion):''}</td>
    <td><b>${valid?num(e.amount):'<s>'+num(e.amount)+'</s>'}</b></td>
    <td>${button('files',count?count+' 份':valid?'<span class="badge warn">待补</span>':'无',e.id)}</td>
    <td>${actions.join(' ')}</td></tr>`;
 }));
 if(!rows.length) body+=`<div class="empty"><svg width="98" height="78" viewBox="0 0 98 78" aria-hidden="true">
 <ellipse cx="49" cy="70" rx="39" ry="5" fill="#edf2f7"/><rect x="18" y="16" width="45" height="52" rx="5" fill="#d7e3ec" transform="rotate(-12 40 40)"/>
 <rect x="30" y="5" width="46" height="62" rx="5" fill="#f3f8fc" stroke="#b6cbdc" stroke-width="1.5"/>
 <path d="M40 20h16M40 29h26M40 38h21M40 47h10" stroke="#aec4d5" stroke-width="4" stroke-linecap="round"/>
 <circle cx="73" cy="55" r="14" fill="#39bba4"/><path d="M67 55h12m-6-6v12" stroke="white" stroke-width="2.6" stroke-linecap="round"/></svg>
 <h3>${ledger.records.length?'没有符合条件的支出':'暂无支出记录'}</h3></div>`;
 $('expense-rows').innerHTML=body;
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
 `<div class="grid"><section class="box pad"><h2>${monitor?'分类':'活动'}预算与支出对比</h2><small>${legend('#a5bdb2','批准预算')}　${legend('#216b58','实际支出')}（元）</small>
 ${rows.map(c=>`<div class="chartrow">${row('<b>'+esc(c.name)+'</b>',num(c.budget)+' / '+num(c.spent))}
 <div class="bar" style="width:${c.budget/max*100}%"></div><div class="bar actual" style="width:${c.spent/max*100}%"></div></div>`).join('')||empty('暂无分类明细')}</section>
 <section class="box pad"><h2>分类支出占比</h2>
 ${t.spent>0?`<div class="pie" style="background:conic-gradient(${slices.join(',')})"></div>`+data.categories.map((c,i)=>row(legend(colors[i%6],c.name),'<b>'+c.share+'%</b>')).join('')+(angle<99.98?row(legend('#e4eaf0','其他类别'),(100-angle).toFixed(2)+'%'):''):empty('当前无有效支出')}</section></div>`+
 box('分类明细',comparison(data.categories))+(!monitor?box('活动明细',comparison(data.activities)):'');
}
function settlement(queue) {
 const last=rounds[0];
 let html=queue.length?box('待审核活动',`<div class="pad row">${queue.map(r=>button('go',esc(ws.activities.find(a=>a.id===r.activityId)?.name),r.activityId,'')).join('')}</div>`):'';
 html+=lockMessage()+box('结算核对',comparison([report.total,...report.categories]),`<a href="/funds?activityId=${activity.id}">查看支出与凭证 →</a>`);
 if(writable()){
   const count=ledger.records.filter(e=>!['APPROVED','VOID'].includes(e.status)).length;
   const returned=rounds.find(r=>r.status==='RETURNED');
   if(returned) html+=`<div class="notice warn break">第 ${returned.versionNo} 轮退回意见　${esc(returned.opinion)}</div>`;
   html+=`<form class="box pad" id="settlement"><h2>结算申请</h2>
    <div class="entry">${!activity.ended?'活动尚未结束':count?count+' 笔支出尚未通过审核　'+button('unfinished','查看支出'):'已审核支出 '+ledger.records.filter(e=>e.status==='APPROVED').length+' 笔'}</div>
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
  <div class="actions">${button('close','取消','','')}<button class="primary">${e?'保存更正':'保存草稿'}</button></div></form>`);
}
function vouchers(e) {
 const allow=editable(e);
 dialog('支出凭证',`<p class="break">${esc(e.purpose)}　${money(e.amount)}</p>
 <div id="vouchers" data-id="${e.id}">${links(files(e.id),'expenses/'+e.id,allow)||empty('尚未上传凭证')}</div>
 ${allow?`<form id="upload" data-id="${e.id}"><label>补传凭证 · PDF、JPEG 或 PNG，单份不超过 10 MB<input type="file" name="file" required accept=".jpg,.jpeg,.png,.pdf"></label><div class="actions"><button class="primary">上传凭证</button></div></form>`:''}`);
}
async function audit(e) {
 const [records,rounds]=await Promise.all([api('expenses/'+e.id+'/history'),api('expenses/'+e.id+'/submissions')]);
 const reviews=rounds.map(r=>`<div class="entry"><b>第 ${r.roundNo} 轮</b>　${badge(r.result)}
   <p class="break">${esc(r.purpose)}　${money(r.amount)}　${esc(r.submitter)}　${r.submittedAt}</p>
   ${links(JSON.parse(r.files),'expenses/'+e.id+'/submissions/'+r.roundNo)}
   ${r.reviewer?`<p class="break">${esc(r.reviewer)}　${r.reviewedAt}　${esc(r.opinion)}</p>`:''}</div>`).join('');
 const names={APPROVED:'审核通过',RETURNED:'退回修改',SUBMIT:'提交审核',REOPEN:'发起更正',CREATE:'登记支出',EDIT:'更正支出',VOID:'作废支出',UPLOAD:'上传凭证',REMOVE:'移除凭证'};
 function summary(value){
   if(!value) return '';
   const r=JSON.parse(value);
   return esc(r.amount?[r.expenseDate,r.category,r.purpose,money(r.amount)].join(' · '):r.originalName||r.name);
 }
 dialog('操作记录',reviews+records.map(r=>`<div class="entry"><b>${names[r.action]}</b>　${esc(r.operator)}　<small>${r.time}</small>
 <p>${summary(r.beforeData)}${r.action==='EDIT'?' → ':''}${r.action==='VOID'?'':summary(r.afterData)}</p>${esc(r.reason)}</div>`).join('')||empty('暂无操作记录'));
}

document.addEventListener('click',event=>{
 const btn=event.target.closest('[data-action]');
 if(!btn) return;
 const {action,id}=btn.dataset;
 const e=ledger?.records.find(x=>x.id==id);
 run(async()=>{
   switch(action){
    case 'close': modal.close(); break;
    case 'history': await showHistory();break;
    case 'go': modal.close();tab='settle';await load(+id);break;
    case 'reset': await display();break;
    case 'unfinished': location.assign('/funds?activityId='+activity.id);break;
    case 'pending': resetFilters();filter='PENDING';tab='list';await load(+id);break;
    case 'send':
      if(confirm('提交审核后，支出和凭证将锁定。确认提交？')){
        await api('expenses/'+id+'/submit','POST',{version:e.version});
        resetFilters();await done('支出已提交审核');
      }
      break;
    case 'reviewExpense':
      dialog('审核支出',`<p class="break">${esc(activity.name)}　${esc(e.submitter)}　第 ${e.roundNo} 轮</p>
        <p class="break">${e.expenseDate}　${esc(e.category)}　${esc(e.purpose)}　<b>${money(e.amount)}</b></p>
        <h3>本轮凭证</h3>${links(files(e.id),'expenses/'+e.id)}
        <form id="reviewExpense" data-id="${id}" data-version="${e.version}">
        <label>审核意见<textarea name="opinion" maxlength="1000" placeholder="退回时需说明原因"></textarea></label>
        <div class="actions"><button value="RETURNED">退回修改</button><button class="primary" value="APPROVED">审核通过</button></div></form>`);
      break;
    case 'reopen':
      dialog('发起更正',`<form id="reopen" data-id="${id}"><p class="break">${esc(e.purpose)}　${money(e.amount)}</p>
        <p>退回草稿后将暂时扣除本笔实支，须重新审核。</p>
        <label>更正原因<textarea name="reason" required maxlength="1000"></textarea></label>
        <div class="actions"><button class="danger">确认更正</button></div></form>`);
      break;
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
document.querySelector('.funds').addEventListener('submit',event=>{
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
      resetFilters();
      if(file?.name){
        try {await upload(result.id,file);}
        catch(err){await done('已保存草稿，凭证未上传。'+err.message+'，请稍后补传。');return;}
      }
      await done(id?'支出已更正，请重新提交':'支出草稿已保存');
      break;
    }
    case 'reviewExpense':
      if(!['RETURNED','APPROVED'].includes(choice)) return;
      if(choice==='RETURNED'&&!data.opinion.trim()) throw Error('请填写退回意见');
      if(!confirm(choice==='APPROVED'?'确认凭证、金额与用途无误并计入实支？':'确认退回给提交人？')) return;
      await api('expenses/'+id+'/review','POST',{...data,result:choice,version:+form.dataset.version});
      await done(choice==='APPROVED'?'支出审核通过，已计入实支':'已退回修改');break;
    case 'reopen':
      await api('expenses/'+id+'/reopen','POST',{...data,version:e.version});
      resetFilters();await done('已转为草稿，请更正后重新提交');break;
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
const requested=navigation.get('tab');
if(Object.hasOwn(pages,requested))tab=requested;
if(requested==='history')tab='chart';
run(async()=>{
 await load(Number(navigation.get('activityId')));
 if(!activity)return;
 if(requested==='monitor')$('monitor').open=true;
 if(requested==='history')await showHistory();
 if(tab==='list' && navigation.get('action')==='add' && writable())edit();
});
