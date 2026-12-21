import {api,setup,inspectProduct,resetLogs,localStep} from './inspector.js?v=reset1'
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
const states={ON_SALE:'在售',PENDING:'待上架',SOLD:'已售出',OFF_SHELF:'已下架'}
const esc=v=>String(v??'').replaceAll('&','&amp;').replaceAll('<','&lt;').replaceAll('>','&gt;').replaceAll('"','&quot;')
let user=JSON.parse(sessionStorage.getItem('session')||'null'), items=catalog, view='market', filter='ALL', term='', timer, busy=false
// 只记住买家对应的演示卖家，不把登录凭据写入本地长期存储。
const roundKey=buyer=>'market.round.'+buyer.userId+'.'+buyer.studentId
let showAll=false
if(user){
  const legacy=JSON.parse(sessionStorage.getItem('seller')||'null')
  setUser({...user,demoSellerId:user.demoSellerId||legacy?.userId})
}
setup(()=>user)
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
const call=async(path,data,actor=user,origin)=>(await api('/api/'+path,actor,data,origin)).body
function setUser(value){
  showAll=false
  user=value
  sessionStorage.removeItem('seller')
  if(value){
    if(value.demoSellerId)localStorage.setItem(roundKey(value),String(value.demoSellerId))
    else value.demoSellerId=Number(localStorage.getItem(roundKey(value)))||undefined
    sessionStorage.setItem('session',JSON.stringify(value))
  }
  else{sessionStorage.removeItem('session');items=catalog;inspectProduct()}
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
// 旧账号没有轮次记录。按卖家找最新一套完整的演示商品，已售商品也参与识别。
function latestRound(products){
  const sellers=new Map()
  for(const p of products){
    if(p.sellerNickname!=='小林'||!imageFor(p))continue
    if(!sellers.has(p.sellerId))sellers.set(p.sellerId,new Map())
    sellers.get(p.sellerId).set(p.title,p.id)
  }
  let newest=0, sellerId
  for(const [id,titles] of sellers){
    const last=Math.max(...titles.values())
    if(titles.size===catalog.length&&last>newest){newest=last;sellerId=id}
  }
  return sellerId
}
async function load(){
  if(!user)return
  if(view==='mine'){items=await productsBy(user.userId);return}
  if(showAll){items=await productsBy();return}
  if(!user.demoSellerId){
    const all=await productsBy()
    const seller=latestRound(all)
    if(!seller){items=all;return}
    setUser({...user,demoSellerId:seller})
    items=all.filter(p=>p.sellerId===seller||p.sellerId===user.userId)
    return
  }
  const sale=await productsBy(user.demoSellerId)
  const mine=user.userId===user.demoSellerId||user.newBuyer?[]:await productsBy(user.userId)
  items=[...sale,...mine]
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
  main.innerHTML='<div class="row"><h1>校园闲置市场</h1><input type="search" id="query" aria-label="搜索商品" placeholder="搜索闲置好物" value="'+esc(term)+'"></div><div id="hero"></div><div class="row" id="heading"><h2>在售好物</h2><button class="primary" id="start">'+(user?'刷新商品':'体验市场')+'</button></div><div id="filters" class="filters"></div><div id="goods" class="grid"></div>'
  if(user?.demoSellerId){
    const scope=document.createElement('button')
    scope.textContent=showAll?'返回本轮':'查看全部轮次'
    scope.onclick=()=>run(async()=>{
      showAll=!showAll
      filter='ALL';term=''
      await load();market()
    })
    $('start').before(scope)
  }
  $('query').oninput=e=>{term=e.target.value;goods()}
  $('query').onchange=()=>localStep('搜索商品',term,'goods')
  $('start').onclick=()=>user?run(async()=>{await load();goods();toast('商品已更新')}):welcome()
  goods()
}
function goods(){
  $('filters').innerHTML=Object.entries(labels).map(([k,v])=>'<button class="'+(filter===k?'active':'')+'" data-cat="'+k+'">'+v+'</button>').join('')
  $('heading').querySelector('h2').textContent=!user?'在售好物 · 预览':showAll?'全部轮次 · 在售':user.demoSellerId?'本轮在售':'在售好物'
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
function welcome(){
  modal('进入市场','<p>准备手动演示会新建卖家、上架五件商品，随后从注册买家开始记录。原有数据保留。</p><button id="manual" class="primary">准备手动演示</button><button id="demo">创建一轮演示</button> <button id="login">已有账号登录</button>')
  $('login').onclick=()=>auth(false)
  $('demo').onclick=()=>prepare(false)
  $('manual').onclick=()=>prepare(true)
}
function prepare(manual){
  run(async()=>{
    const b=$(manual?'manual':'demo')
    const label=b.textContent
    sheet.querySelectorAll('button').forEach(el=>el.disabled=true)
    sheet.oncancel=e=>e.preventDefault()
    try{
      b.textContent='正在创建账号…'
      const seller=await account('S','小林')
      for(const [i,p] of catalog.entries()){
        b.textContent='正在上架 '+(i+1)+' / 5'
        const {title,price,category,description,conditionLevel}=p
        const item=await call('products',{title,price,category,description,conditionLevel,sellerId:seller.userId},seller,'prepare')
        await call('products/'+item.id+'/approve',{},seller,'prepare')
      }
      if(manual){
        setUser(null)
        market()
        resetLogs()
        auth(true,seller.userId)
      }else{
        const buyer=await account('B','小余')
        setUser({...buyer,demoSellerId:seller.userId,newBuyer:true})
        sheet.close();await go('market')
      }
    }finally{
      sheet.oncancel=null
      sheet.querySelectorAll('button').forEach(el=>el.disabled=false)
      b.textContent=label
    }
  })
}
async function account(prefix,nickname){
  const credentials={studentId:prefix+Date.now(),password:crypto.randomUUID()}
  await call('users',{...credentials,nickname},null,'account')
  return call('auth/login',credentials,null,'account')
}
function auth(register,sellerId,studentId){
  modal(register?'注册':'登录','<form><input name="studentId" placeholder="学号" aria-label="学号" maxlength="20" required>'+(register?'<input name="nickname" placeholder="昵称" aria-label="昵称" required maxlength="32">':'')+'<input name="password" type="password" aria-label="密码" placeholder="密码（至少 8 位）" minlength="8" maxlength="40" required><button class="primary">'+(register?'注册':'登录')+'</button></form><button id="switch">'+(register?'已有账号':'注册新账号')+'</button>')
  const form=sheet.querySelector('form')
  if(studentId){
    form.elements.studentId.value=studentId
    form.elements.password.focus()
    sheet.querySelector('output').textContent='注册成功，请输入刚才的密码登录。'
  }
  $('switch').onclick=()=>auth(!register,sellerId)
  sheet.querySelector('form').onsubmit=e=>{
    e.preventDefault()
    const data=Object.fromEntries(new FormData(e.target))
    run(async()=>{
      if(register){
        await call('users',data,null)
        auth(false,sellerId,data.studentId.trim())
        return
      }
      const buyer=await call('auth/login',{studentId:data.studentId,password:data.password},null)
      setUser(sellerId?{...buyer,demoSellerId:sellerId,newBuyer:buyer.studentId===studentId}:buyer)
      sheet.close();await go('market')
    })
  }
}
function publish(){
  if(!user)return welcome()
  modal('发布闲置','<form><input name="title" aria-label="商品名称" placeholder="商品名称" maxlength="60" required><input name="price" type="number" aria-label="价格" placeholder="价格（元）" min=".01" step=".01" required><select name="category" aria-label="分类">'+Object.entries(labels).slice(1).map(([k,v])=>'<option value="'+k+'">'+v+'</option>').join('')+'</select><input name="description" aria-label="说明" placeholder="补充说明" maxlength="500"><p>默认八成新，发布后可在详情页演示审核。</p><button class="primary">提交发布</button></form>')
  sheet.querySelector('form').onsubmit=e=>{
    e.preventDefault()
    const data=Object.fromEntries(new FormData(e.target))
    run(async()=>{
      const p=await call('products',{...data,price:Number(data.price),conditionLevel:'GOOD',sellerId:user.userId})
      setUser({...user,newBuyer:false})
      sheet.close();detail(p)
    })
  }
}
function detail(p){
  inspectProduct(p.id)
  const own=p.sellerId===user?.userId
  const action=p.status==='PENDING'&&own?'审核上架':p.status==='ON_SALE'&&!own?'立即购买':''
  main.innerHTML='<button data-view="market">‹ 返回市场</button><section class="detail">'+photo(p,'cover')+'<div><small>'+labels[p.category]+'　·　'+states[p.status]+'　·　#'+p.id+'</small><h1>'+esc(p.title)+'</h1><h2>¥'+Number(p.price)+'</h2><p>'+esc(p.description)+'</p><p>卖家　'+esc(p.sellerNickname)+'　·　校内面交</p>'+(action?'<button id="action" class="primary">'+action+'</button>':'')+' <button id="reload">刷新状态</button></div></section>'
  $('reload').onclick=()=>run(()=>openItem(p))
  if(action)$('action').onclick=()=>{
    if(own)return run(async()=>{
      detail(await call('products/'+p.id+'/approve',{}))
      toast('已上架，可返回市场查看')
    })
    localStep('点击立即购买',p.title+' · 等待确认','detail')
    modal('确认购买','<p>'+esc(p.title)+'　¥'+Number(p.price)+'</p><p>本地演示会将商品标为已售，不涉及付款。</p><button id="buy" class="primary">确认购买</button>')
    $('buy').onclick=()=>run(async()=>{
      const sold=await call('purchases',{productId:p.id,buyerId:user.userId})
      sheet.close();detail(sold);toast('购买成功，可在消息中查看通知')
    })
  }
}
async function openItem(p){
  if(!user)return welcome()
  detail(await call('products/'+p.id));window.scrollTo(0,0)
}
function resetDemo(){
  modal('重置演示商品','<p>把本轮已售的演示商品重新上架。保留账号、商品编号和历史消息，不会创建新商品。</p><button class="primary" id="confirmReset">确认重新上架</button>')
  $('confirmReset').onclick=()=>run(async()=>{
    const result=await call('products/demo/reset',{sellerId:user.demoSellerId})
    sheet.close()
    showAll=false
    await go('market')
    toast(result.restored?'已重新上架 '+result.restored+' 件商品':'没有需要重新上架的商品')
  })
}
async function go(next){
  view=next
  document.querySelectorAll('nav [data-view]').forEach(b=>b.setAttribute('aria-current',b.dataset.view===view))
  if(view==='market'){
    filter='ALL';term='';await load();market()
  }else if(!user){
    main.innerHTML='<h1>我的商小淘</h1><section><p>登录后查看发布的商品和交易通知。</p><button class="primary" id="signin">登录或注册</button> <button id="demoOpen">体验市场</button></section>'
    $('signin').onclick=()=>auth(false);$('demoOpen').onclick=welcome
  }else if(view==='inbox'){
    const messages=await call('notifications/'+user.userId)
    main.innerHTML='<div class="row"><h1>交易消息</h1><button data-view="inbox">刷新</button></div>'+ (messages.map(m=>'<article><b>购买成功　·　商品 #'+Number(m.productId)+'</b><p>'+esc(m.message)+'</p><small>'+new Date(m.createdAt).toLocaleString()+'</small></article>').join('')||'<section>暂无消息，异步通知可能稍后送达。</section>')
  }else{
    main.innerHTML='<h1>我的商小淘</h1><section><div class="row"><b>学号 '+esc(user.studentId)+' · #'+user.userId+'</b><button id="logout">退出登录</button></div><button id="newRound">新一轮演示</button></section><h2>我发布的</h2><section id="mine">正在加载…</section>'
    $('logout').onclick=()=>{localStep('退出登录','移除当前登录会话','setUser');setUser(null);go('market')}
    if(user.userId===39&&[38,40].includes(user.demoSellerId)){
      const reset=document.createElement('button')
      reset.className='primary'
      reset.id='resetDemo'
      reset.textContent='重置演示商品'
      reset.onclick=resetDemo
      $('newRound').before(reset,' ')
      $('newRound').textContent='另建一轮（新增账号）'
    }
    $('newRound').onclick=welcome;localStep('打开我的','查看账号和发布的商品','go')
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
  if(b.dataset.cat){localStep('切换分类',b.textContent,'goods');filter=b.dataset.cat;goods()}
  if(b.dataset.item)run(()=>openItem(items[Number(b.dataset.item)]))
})
market()
run(()=>go('market'))
