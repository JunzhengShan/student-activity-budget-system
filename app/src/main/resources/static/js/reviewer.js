const el=id=>document.getElementById(id);
const number=new Intl.NumberFormat('zh-CN',{minimumFractionDigits:2,maximumFractionDigits:2});
function element(tag,text){
  const node=document.createElement(tag);
  node.textContent=text;
  return node;
}
let selected=null, busy=false, sequence=0;
const notes=new Map();
const form=el('decision');
function message(text,error=false){
  el('feedback').className=error?'alert alert-error':'alert';
  el('feedback').hidden=!text;
  el('feedback').textContent=text;
}
async function api(path,body){
  const config={cache:'no-store'};
  if(body){
    config.method='POST';
    config.headers={'Content-Type':'application/json',
      [document.querySelector('meta[name="csrf-header"]').content]:document.querySelector('meta[name="csrf"]').content};
    config.body=JSON.stringify(body);
  }
  const response=await fetch('/api/'+path,config);
  if(response.redirected){location.assign('/login');throw Error('请重新登录');}
  const result=await response.json().catch(()=>null);
  if(!response.ok||!result||result.code)throw Error(result?.message||'读取失败，请刷新重试。');
  return result.data;
}
async function select(item,row){
  if(busy)return;
  const token=++sequence;
  if(selected)notes.set(selected.id,form.elements.opinion.value);
  selected=item;
  document.querySelectorAll('#pending tr').forEach(tr=>tr.classList.toggle('selected',tr===row));
  el('purpose').textContent=item.purpose;
  el('org').textContent=item.organization;
  el('amount').textContent='¥ '+number.format(item.amount);
  el('activity').textContent=item.activity;
  el('category').textContent=item.category+' · '+item.expenseDate;
  el('submitter').textContent=item.submitter+' · 第 '+item.roundNo+' 轮';
  form.elements.opinion.value=notes.get(item.id)||'';
  form.hidden=true;
  const container=el('attachments');
  container.replaceChildren(element('p','正在读取凭证…'));
  try{
    const path='expenses/'+item.id+'/submissions';
    const rounds=await api(path);
    if(token!==sequence)return;
    const current=rounds.find(r=>r.roundNo===item.roundNo&&r.result==='PENDING');
    if(!current)throw Error('记录已变更，请刷新。');
    container.replaceChildren();
    for(const r of rounds){
      const holder=element('details','');
      holder.open=r===current;
      holder.append(element('summary',r===current?'本轮凭证':'第 '+r.roundNo+' 轮 · '+r.purpose+' · ¥'+number.format(r.amount)));
      if(r.reviewer&&r.reviewedAt)holder.append(element('p',r.reviewer+' · '+r.reviewedAt+'　'+(r.opinion||'')));
      for(const file of JSON.parse(r.files)){
        const a=element('a','下载　'+file.originalName);
        a.href='/api/'+path+'/'+r.roundNo+'/attachments/'+file.id;
        holder.append(a);
        if(r===current&&['image/png','image/jpeg'].includes(file.mimeType)){
          const image=element('img','');
          image.alt=file.originalName;
          image.src=a.href;
          holder.append(image);
        }
      }
      container.append(holder);
    }
    form.hidden=false;
  }catch(e){if(token===sequence)container.textContent=e.message;}
}
async function load(){
  const rows=await api('reviews/expenses/queue');
  el('quantity').textContent=rows.length?rows.length+' 笔待处理':'暂无待审核支出';
  el('queue').hidden=!rows.length;
  el('pending').replaceChildren();
  selected=null;
  for(const item of rows){
    const tr=element('tr',''),title=element('td',item.purpose),action=element('td',''),btn=element('button','核对凭证');
    title.append(element('small',item.activity));
    btn.className='bare';
    btn.onclick=()=>{select(item,tr);if(innerWidth<820)el('check').scrollIntoView();};
    action.append(btn);
    tr.append(element('td',item.submittedAt.slice(0,10)),title,element('td',number.format(item.amount)),action);
    el('pending').append(tr);
  }
  if(rows.length)await select(rows[0],el('pending').firstChild);
}
form.onsubmit=async event=>{
  event.preventDefault();
  const result=event.submitter?.value,opinion=form.elements.opinion.value.trim();
  if(busy||!selected||!result)return;
  const pass=result==='APPROVED';
  if(!pass&&!opinion){message('请填写退回意见。',true);form.elements.opinion.focus();return;}
  if(!confirm(pass?'确认审核通过并计入实支？':'确认退回给提交人？'))return;
  busy=true;
  try{
    await api('expenses/'+selected.id+'/review',{result,opinion,version:selected.version});
    notes.delete(selected.id);
    message(pass?'支出已通过，已计入实支。':'支出已退回。');
    el('queue').hidden=true;
    busy=false;
    await load();
  }catch(e){message(e.message,true);}finally{busy=false;}
};
load().catch(e=>{el('quantity').textContent='读取失败';message(e.message,true);});
