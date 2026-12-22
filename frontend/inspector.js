const $=id=>document.getElementById(id)
let sources,lastProduct,sequence=0
const logs=[]
const mapReady=fetch('source-map.json',{cache:'no-store'}).then(r=>r.json()).then(m=>sources=m).catch(()=>{})
const redact=(k,v)=>/password|token|secret|authorization/i.test(k)?'已隐藏':v
const safe=value=>JSON.parse(JSON.stringify(value,redact))

// 路由只解释源码，不冒充服务端实测链路。第三项是默认展开的方法。
function describe(url,method,origin){
  const post=method==='POST'
  const flow=(title,client,service,focus,...steps)=>({
    title,focus,keys:[origin||client,'AuthGlobalFilter',service+'-service',...steps]
  })
  if(url.startsWith('/actuator'))return {title:'检查网关',keys:['health'],focus:'health'}
  if(url.startsWith('/demo/health/')){
    const name=url.split('/').pop()
    return {title:'检查 '+name,keys:['health',name+'-health'],focus:name+'-health'}
  }
  if(url.includes('/auth/'))return flow('登录账号','auth','user','AuthService','AuthController','AuthService')
  if(url.includes('/users'))return flow('注册账号','auth','user','UserService.register','UserController','UserService.register')
  if(url.endsWith('/demo/reset'))return flow('重置演示商品','resetDemo','product','DemoResetController','DemoResetController','ProductRepository.resetSold')
  if(!post&&url.includes('/purchases')){
    const key=url.includes('/purchases/')?'PurchaseService.detail':'PurchaseService.list'
    return flow('查询订单','orders','purchase',key,key)
  }
  if(url.includes('/purchases/'))return flow(url.endsWith('/confirm')?'确认收货':url.endsWith('/cancel')?'取消订单':'重试订单','orderDetail','purchase','PurchaseService.change','PurchaseService.change','ProductClient','ProductService','ProductRepository','PurchaseEventPublisher','PurchaseCompletedListener')
  if(url.includes('/purchases'))return flow('确认购买','detail','purchase','PurchaseService','PurchaseController','PurchaseService','PurchaseService.change','ProductClient','ProductService','UserClient','UserService','ProductRepository','PurchaseEventPublisher','PurchaseCompletedListener')
  if(url.includes('/notifications'))return flow('查看交易消息','go','notification','NotificationController','NotificationController')
  if(url.endsWith('/approve'))return flow('审核上架','detail','product','ProductService.approve','ProductService.approve')
  if(post)return flow('发布商品','publish','product','ProductService.publish','ProductService.publish')
  if(url.includes('?'))return {...flow('加载商品列表','productsBy','product','ProductService.search','ProductService.search'),keys:['load',...(!url.includes('sellerId=')?['latestRound']:[]),'productsBy','AuthGlobalFilter','product-service','ProductService.search']}
  return flow(origin==='probe'?'连查商品详情':'查看商品详情','openItem','product','ProductController','ProductController')
}
const notes={
  'PurchaseService.change':'推进订单并通知','PurchaseService.list':'按买卖身份查询','PurchaseService.detail':'核对订单归属',orders:'我的订单',orderDetail:'面交操作',
  DemoResetController:'核对演示账号和轮次','ProductRepository.resetSold':'仅恢复指定的已售商品',
  AuthGlobalFilter:'公开接口放行与身份验证',AuthService:'核对密码并签发令牌',AuthController:'接收登录信息',
  UserController:'接收注册信息','UserService.register':'学号查重与密码哈希',UserService:'读取用户资料',
  ProductController:'返回商品和实例标识','ProductService.publish':'发布商品',load:'限定演示轮次',latestRound:'识别历史演示批次','ProductService.search':'筛选商品',
  'ProductService.approve':'审核上架',PurchaseController:'接收购买请求',PurchaseService:'检查开关，保存订单快照',
  ProductClient:'按服务名调用商品服务',ProductService:'校验购买资格与在售状态',UserClient:'查询买家信用分',
  ProductRepository:'锁定商品行，避免并发修改',PurchaseEventPublisher:'发送订单事件',
  PurchaseCompletedListener:'异步消费事件',NotificationController:'读取买家通知'
}
function add(parent,tag,text,cls){
  const el=document.createElement(tag)
  if(text!=null)el.textContent=text
  if(cls)el.className=cls
  parent.append(el)
  return el
}
function codePanel(parent,item){
  const col=add(parent,'div',null,'codeCol')
  add(col,'h3','对应代码')
  const select=add(col,'select')
  select.setAttribute('aria-label','选择源码位置')
  for(const key of item.keys){
    const label=notes[key]|| (key.includes('-')?'网关路由':'网页操作')
    add(select,'option',label+' · '+key).value=key
  }
  const link=add(col,'a')
  const pre=add(col,'pre')
  select.value=item.focus
  select.onchange=()=>{
    const key=select.value, location=sources?.links?.[key]
    link.removeAttribute('href')
    link.textContent=''
    pre.textContent=sources?.snippets?.[key]||'请在项目目录运行 python3 scripts/source-map.py 后刷新。'
    pre.scrollTop=0
    if(!location)return
    const [file,line]=location
    link.href='vscode://file'+encodeURI(sources.root+'/'+file)+':'+line
    link.title=file
    link.textContent=file.split('/').pop()+':'+line+'　打开 VS Code ↗'
  }
  select.onchange()
}
function render(){
  const rail=$('history'),record=$('record')
  rail.replaceChildren();record.replaceChildren()
  const requests=logs.filter(x=>x.url)
  $('summary').textContent=logs.length+' 步操作　·　'+requests.length+' 次请求　·　'+requests.filter(x=>x.failed).length+' 次失败'
  if(!logs.length)add(record,'article','暂无记录。返回市场进行操作，再打开回放。')
  for(const item of logs){
    const n=String(item.id).padStart(2,'0')
    const jump=add(rail,'button',n+'　'+item.title,item.failed?'failed':'')
    const card=add(record,'article')
    jump.onclick=()=>{
      rail.querySelector('.active')?.classList.remove('active')
      jump.classList.add('active')
      card.scrollIntoView({block:'start'})
    }
    const head=add(card,'div',null,'row')
    add(head,'h2',n+'　'+item.title)
    add(head,'small',item.time+'　'+(item.url?'HTTP '+item.status+' · '+item.ms+' ms':'页面操作'),item.failed?'failed':'')
    if(item.url)add(card,'code',item.method+' '+item.url+(item.instance?'　·　实例 '+item.instance:''))
    const grid=add(card,'div',null,item.url?'triptych':'pair')
    if(item.url){
      const req=add(grid,'div')
      add(req,'h3','发送的请求')
      add(req,'small',item.user!=null?'用户 #'+item.user+' · Bearer 已隐藏':'公开请求')
      add(req,'pre',item.request?JSON.stringify(item.request,null,2):'GET 无请求体，参数见上方地址。')
      const res=add(grid,'div')
      add(res,'h3','服务响应')
      add(res,'pre',JSON.stringify(item.response,null,2)??'无响应体')
    }else add(grid,'p',item.description+'。此步仅更新页面，没有发送请求。')
    codePanel(grid,item)
  }
}
function startStep(info){
  return {...info,id:++sequence,time:new Date().toLocaleTimeString('zh-CN',{hour12:false})}
}
function save(item){
  logs.push(item)
  logs.sort((a,b)=>a.id-b.id)
  if($('panel').open)render()
}
export function localStep(title,description,key){
  save(startStep({title,description,keys:[key],focus:key}))
}
export async function api(url,user,data,origin){
  const method=data?'POST':'GET', headers={}
  if(user)headers.Authorization='Bearer '+user.accessToken
  if(data)headers['Content-Type']='application/json'
  const start=performance.now()
  const entry=startStep({...describe(url,method,origin),url,method,user:user?.userId,status:'断开',request:data})
  try{
    const r=await fetch(url,{method,headers,body:data ? JSON.stringify(data) : undefined,cache:'no-store',signal:AbortSignal.timeout(15000)})
    entry.status=r.status
    entry.instance=r.headers.get('X-Product-Instance')
    const raw=await r.text()
    try{entry.response=JSON.parse(raw)}catch{entry.response=raw}
    if(!r.ok)throw Object.assign(Error(entry.response?.message||'HTTP '+r.status),{status:r.status})
    return {body:entry.response,instance:entry.instance}
  }catch(e){entry.failed=true;entry.response??=e.message;throw e}
  finally{
    entry.ms=Math.round(performance.now()-start)
    save(safe(entry))
  }
}
export function inspectProduct(id){lastProduct=id;$('stats').textContent=id?'当前商品 #'+id:''}
export function resetLogs(){logs.length=0;sequence=0;inspectProduct();render()}
export function setup(current){
  const panel=$('panel')
  async function toggle(){
    if(panel.open)return panel.close()
    if($('sheet').open)return
    await mapReady
    render()
    panel.showModal()
    $('stream').scrollTop=0
    $('history').scrollTop=0
  }
  $('clear').onclick=()=>{
    if($('probe').disabled||$('health').disabled)return
    if(confirm('清空本页回放记录？登录和交易数据会保留。')){
      const id=lastProduct
      resetLogs();inspectProduct(id)
    }
  }
  $('toggle').onclick=$('close').onclick=$('review').onclick=$('brand').ondblclick=toggle
  document.addEventListener('keydown',e=>{
    if(e.shiftKey&&e.code==='KeyD'&&!e.repeat&&!e.target.matches('input,textarea'))toggle()
  })
  $('health').onclick=async function health(){
    if(!current())return $('stats').textContent='请先登录或创建一轮演示。'
    const names=['gateway','user','product','purchase','notification']
    $('health').disabled=true
    $('stats').textContent='正在检查…'
    const results=await Promise.all(names.map(async n=>{
      try{
        const {body}=await api(n==='gateway'?'/actuator/health':'/demo/health/'+n,current())
        return n+'  ·  '+body.status
      }catch(e){return n+'  ·  '+e.message}
    }))
    $('health').disabled=false
    $('stats').textContent=results.join('\n')
  }
  $('probe').onclick=async function probe(){
    const id=lastProduct
    if(!id||!current())return $('stats').textContent='请先登录并打开一件商品。'
    $('probe').disabled=true
    const counts=new Map()
    try{
      for(let i=0;i<6;i++){
        const {body,instance}=await api('/api/products/'+id,current(),undefined,'probe')
        const key=(instance||'无实例标识')+' · '+body.status
        counts.set(key,(counts.get(key)||0)+1)
        $('stats').textContent='商品 #'+id+'\n'+Array.from(counts,([k,v])=>k+' × '+v).join('\n')
      }
    }catch(e){$('stats').textContent=e.message}
    finally{$('probe').disabled=false}
  }
}
