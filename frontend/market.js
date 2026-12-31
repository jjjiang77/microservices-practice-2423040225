const $=id=>document.getElementById(id)
const main=$('main'), sheet=$('sheet')
const catalog=[
 ['炫彩背光机械键盘',169,'ELECTRONICS','keys.png','全尺寸键位，带掌托。'],
 ['漫步者无线耳机',89,'ELECTRONICS','buds.jpg','青绿色半入耳耳机，含充电仓。'],
 ['考研数学基础 30 讲',18,'TEXTBOOK','book.jpg','张宇考研数学系列，线性代数分册。'],
 ['ATX 660 山地车',799,'LARGE_ITEM','bike.jpg','灰色车架，适合校园通勤。'],
 ['折叠阅读台灯',32,'DAILY','lamp.jpg','白色长条灯头，适合宿舍书桌。']
].map(([title,price,category,image,description])=>({title,price,category,image,description,status:'ON_SALE',conditionLevel:'GOOD'}))
const labels={ALL:'全部',TEXTBOOK:'教材',ELECTRONICS:'数码',DAILY:'生活',LARGE_ITEM:'大件',CLOTHING:'服饰'}
const states={RESERVED:'已预留',ON_SALE:'在售',PENDING:'待上架',SOLD:'已售出',OFF_SHELF:'已下架'}
const esc=v=>String(v??'').replaceAll('&','&amp;').replaceAll('<','&lt;').replaceAll('>','&gt;').replaceAll('"','&quot;')
let user=JSON.parse(sessionStorage.getItem('session')||'null'), items=catalog, view='market', filter='ALL', term='', timer, busy=false
function toast(text){
  clearTimeout(timer)
  $('toast').textContent=text;$('toast').hidden=false
  timer=setTimeout(()=>$('toast').hidden=true,4200)
}
async function run(action){
  if(busy)return
  busy=true;main.setAttribute('aria-busy','true')
  try{await action()}
  catch(e){
    if(user&&e.status===401){
      sheet.close();setUser(null);market();toast('登录已过期，请重新登录');return
    }
    if(sheet.open)sheet.querySelector('output').textContent=e.message
    else toast(e.message)
  }finally{busy=false;main.removeAttribute('aria-busy')}
}
async function call(path,data,actor=user){
  const headers={}
  if(actor)headers.Authorization='Bearer '+actor.accessToken
  if(data)headers['Content-Type']='application/json'
  const response=await fetch('/api/'+path,{
    method:data?'POST':'GET',headers,body:JSON.stringify(data),
    cache:'no-store',signal:AbortSignal.timeout(15000)
  })
  const raw=await response.text()
  let body
  try{body=JSON.parse(raw)}catch{body=raw}
  if(!response.ok)throw Object.assign(Error(body?.message||'HTTP '+response.status),{status:response.status})
  return body
}
function setUser(value){
  user=value
  if(value)sessionStorage.setItem('session',JSON.stringify(value))
  else{sessionStorage.removeItem('session');items=catalog}
}
async function productsBy(sellerId){
  const scope=sellerId==null?'':'&sellerId='+encodeURIComponent(sellerId)
  const list=[]
  for(let page=0;page<100;page++){
    const result=await call('products?size=100&page='+page+scope)
    list.push(...result.content)
    if(page+1>=result.totalPages)break
  }
  return list
}
async function load(){
  if(user)items=await productsBy(view==='mine'?user.userId:null)
}
function imageFor(p){
  return catalog.find(item=>item.title===p.title)?.image
}
function photo(p,cls=''){
  const file=imageFor(p)
  return file?'<img class="'+cls+'" src="images/'+file+'" alt="'+esc(p.title)+'">':'<div class="placeholder">'+labels[p.category]+'</div>'
}
function card(p){
  return '<button class="card" data-item="'+items.indexOf(p)+'">'+photo(p)+'<span class="meta"><small>'+labels[p.category]+' · '+states[p.status]+'</small><b>'+esc(p.title)+'</b><strong>¥'+Number(p.price)+'</strong></span></button>'
}
function market(){
  main.innerHTML='<div class="row"><h1>校园闲置市场</h1><input type="search" id="query" aria-label="搜索商品" placeholder="搜索闲置好物" value="'+esc(term)+'"></div><div id="hero"></div><div class="row" id="heading"><h2>在售好物</h2><button class="primary" id="start">'+(user?'刷新商品':'登录或注册')+'</button></div><div id="filters" class="filters"></div><div id="goods" class="grid"></div>'
  $('query').oninput=e=>{term=e.target.value;goods()}
  $('start').onclick=()=>user?run(async()=>{await load();goods();toast('商品已更新')}):auth(false)
  goods()
}
function goods(){
  $('filters').innerHTML=Object.entries(labels).map(([k,v])=>'<button class="'+(filter===k?'active':'')+'" data-cat="'+k+'">'+v+'</button>').join('')
  $('heading').querySelector('h2').textContent=user?'在售好物':'在售好物 · 预览'
  const live=items.filter(p=>p.status==='ON_SALE'&&(filter==='ALL'||filter===p.category)&&p.title.toLowerCase().includes(term.trim().toLowerCase()))
  const hero=!term&&filter==='ALL'&&live.find(p=>imageFor(p)==='keys.png')
  $('hero').innerHTML=hero?'<div class="hero">'+photo(hero)+'<div><small>本周精选　/　数码</small><h2>炫彩背光机械键盘</h2><p>全尺寸键位，带掌托　·　¥'+Number(hero.price)+'</p><button data-item="'+items.indexOf(hero)+'">查看商品　›</button></div></div>':''
  const rest=live.filter(p=>p!==hero).sort((a,b)=>Number(!!imageFor(b))-Number(!!imageFor(a)))
  $('goods').innerHTML=rest.map(card).join('')||'<p>没有符合条件的商品。</p>'
}
function modal(title,html){
  sheet.innerHTML='<div class="row"><h2>'+title+'</h2><button id="dismiss" aria-label="关闭">✕</button></div>'+html+'<output role="alert"></output>'
  $('dismiss').onclick=()=>sheet.close()
  if(!sheet.open)sheet.showModal()
}
function auth(register,studentId){
  modal(register?'注册':'登录','<form><input name="studentId" placeholder="学号" aria-label="学号" maxlength="20" required>'+(register?'<input name="nickname" placeholder="昵称" aria-label="昵称" required maxlength="32">':'')+'<input name="password" type="password" aria-label="密码" placeholder="密码（至少 8 位）" minlength="8" maxlength="40" required><button class="primary">'+(register?'注册':'登录')+'</button></form><button id="switch">'+(register?'已有账号':'注册新账号')+'</button>')
  const form=sheet.querySelector('form')
  if(studentId){
    form.elements.studentId.value=studentId
    form.elements.password.focus()
    sheet.querySelector('output').textContent='注册成功，请输入刚才的密码登录。'
  }
  $('switch').onclick=()=>auth(!register)
  sheet.querySelector('form').onsubmit=e=>{
    e.preventDefault()
    const data=Object.fromEntries(new FormData(e.target))
    run(async()=>{
      if(register){
        await call('users',data,null)
        auth(false,data.studentId.trim())
        return
      }
      const buyer=await call('auth/login',{studentId:data.studentId,password:data.password},null)
      setUser(buyer)
      sheet.close();await go('market')
    })
  }
}
function publish(){
  if(!user)return auth(false)
  modal('发布闲置','<form><input name="title" aria-label="商品名称" placeholder="商品名称" maxlength="60" required><input name="price" type="number" aria-label="价格" placeholder="价格（元）" min=".01" step=".01" required><select name="category" aria-label="分类">'+Object.entries(labels).slice(1).map(([k,v])=>'<option value="'+k+'">'+v+'</option>').join('')+'</select><input name="description" aria-label="说明" placeholder="补充说明" maxlength="500"><p>默认八成新，发布后可在详情页审核上架。</p><button class="primary">提交发布</button></form>')
  sheet.querySelector('form').onsubmit=e=>{
    e.preventDefault()
    const data=Object.fromEntries(new FormData(e.target))
    run(async()=>{
      const p=await call('products',{...data,price:Number(data.price),conditionLevel:'GOOD',sellerId:user.userId})
      sheet.close();detail(p)
    })
  }
}
function detail(p){
  const own=p.sellerId===user?.userId
  const action=p.status==='PENDING'&&own?'审核上架':p.status==='ON_SALE'&&!own?'立即购买':''
  main.innerHTML='<button data-view="market">‹ 返回市场</button><section class="detail">'+photo(p,'cover')+'<div><small>'+labels[p.category]+'　·　'+states[p.status]+'　·　#'+p.id+'</small><h1>'+esc(p.title)+'</h1><h2>¥'+Number(p.price)+'</h2><p>'+esc(p.description)+'</p><p>卖家　'+esc(p.sellerNickname)+'　·　校内面交</p>'+(action?'<button id="action" class="primary">'+action+'</button>':'')+' <button id="reload">刷新状态</button></div></section>'
  $('reload').onclick=()=>run(()=>openItem(p))
  if(action)$('action').onclick=()=>{
    if(own)return run(async()=>{
      detail(await call('products/'+p.id+'/approve',{}))
      toast('已上架，可返回市场查看')
    })
    modal('确认购买','<p>'+esc(p.title)+'　¥'+Number(p.price)+'</p><p>下单后商品将为你预留，面交后再确认收货，不涉及付款。</p><button id="buy" class="primary">确认购买</button>')
    $('buy').onclick=()=>run(async()=>{
      const order=await call('purchases',{productId:p.id})
      sheet.close();orderDetail(order)
    })
  }
}
async function openItem(p){
  if(!user)return auth(false)
  detail(await call('products/'+p.id));window.scrollTo(0,0)
}
const orderStates={PENDING_HANDOVER:'待面交',COMPLETED:'已完成',CANCELLED:'已取消',CREATING:'预留中',CONFIRMING:'确认中',CANCELLING:'取消中'}
async function orders(selling){
  const rows=await call('purchases?selling='+selling)
  main.innerHTML=`<h1>我的订单</h1><button data-view="orders" class="${selling?'':'primary'}">我买到的</button> <button data-view="selling" class="${selling?'primary':''}">我卖出的</button>`+
    (rows.map(o=>`<article class="row"><div><small>#${o.id}　${esc(o.createdAt.replace('T',' '))}</small><p><b>${esc(o.title)}　¥${o.price}</b></p></div><button data-order="${o.id}">${orderStates[o.status]}　›</button></article>`).join('')||'<section>暂无订单</section>')
  main.querySelectorAll('[data-order]').forEach(b=>b.onclick=()=>run(async()=>orderDetail(await call('purchases/'+b.dataset.order))))
}
function orderDetail(o){
  const buyer=o.buyerId===user.userId
  const actions=o.status==='PENDING_HANDOVER'?{confirm:'确认收货',cancel:'取消订单'}:
    ['CREATING','CONFIRMING','CANCELLING'].includes(o.status)?{retry:'重试原操作'}:{}
  main.innerHTML=`<button data-view="${buyer?'orders':'selling'}">‹ 返回订单</button><section>
    <small>订单 #${o.id}　·　商品 #${o.productId}</small><h1>${esc(o.title)}　¥${o.price}</h1>
    <h2>${orderStates[o.status]}</h2><p>买家 #${o.buyerId}　卖家 #${o.sellerId}</p>
    <p>下单 ${esc(o.createdAt.replace('T',' '))}　更新 ${esc(o.updatedAt.replace('T',' '))}</p>
    ${buyer&&o.status==='PENDING_HANDOVER'?'<p>请在校内面交并验货后再确认收货。</p>':''}
    ${buyer?Object.entries(actions).map(([key,label])=>'<button class="'+(key==='cancel'?'':'primary')+'" data-action="'+key+'">'+label+'</button>').join(' '):''}</section>`
  main.querySelectorAll('[data-action]').forEach(b=>b.onclick=()=>run(async()=>orderDetail(await call('purchases/'+o.id+'/'+b.dataset.action,{}))))
  window.scrollTo(0,0)
}
async function go(next){
  view=next
  document.querySelectorAll('nav [data-view]').forEach(b=>b.setAttribute('aria-current',b.dataset.view===(view==='selling'?'orders':view)))
  if(view==='market'){
    filter='ALL';term='';await load();market()
  }else if(!user){
    main.innerHTML='<h1>我的商小淘</h1><section><p>登录后查看发布的商品和交易通知。</p><button class="primary" id="signin">登录或注册</button></section>'
    $('signin').onclick=()=>auth(false)
  }else if(view==='orders'||view==='selling'){
    await orders(view==='selling')
  }else if(view==='inbox'){
    const messages=await call('notifications/'+user.userId)
    main.innerHTML='<div class="row"><h1>交易消息</h1><button data-view="inbox">刷新</button></div>'+ (messages.map(m=>'<article><b>订单通知　·　商品 #'+Number(m.productId)+'</b><p>'+esc(m.message)+'</p><small>'+new Date(m.createdAt).toLocaleString()+'</small></article>').join('')||'<section>暂无消息，异步通知可能稍后送达。</section>')
  }else{
    main.innerHTML='<h1>我的商小淘</h1><section><div class="row"><b>学号 '+esc(user.studentId)+' · #'+user.userId+'</b><button id="logout">退出登录</button></div></section><h2>我发布的</h2><section id="mine">正在加载…</section>'
    $('logout').onclick=()=>{setUser(null);go('market')}
    await load()
    $('mine').innerHTML='<div class="grid">'+(items.filter(p=>p.sellerId===user.userId).map(card).join('')||'<p>还没有发布商品。</p>')+'</div>'
  }
  window.scrollTo(0,0)
}
$('post').onclick=publish
document.addEventListener('click',e=>{
  const b=e.target.closest('button')
  if(!b||busy)return
  if(b.dataset.view)run(()=>go(b.dataset.view))
  if(b.dataset.cat){filter=b.dataset.cat;goods()}
  if(b.dataset.item)run(()=>openItem(items[Number(b.dataset.item)]))
})
market()
run(()=>go('market'))
