const el = id => document.getElementById(id)
const batch = Date.now()
let order, seller, buyer, product, step = 0
const redact = (key, value) => /password|token|secret/i.test(key) ? '已隐藏' : value
async function api(path, user, data) {
  const method = data ? 'POST' : 'GET'
  const headers = {'Content-Type':'application/json'}
  if (user) headers.Authorization = 'Bearer ' + user.accessToken
  const start = performance.now()
  const res = await fetch('/api/'+path, {method, headers, body:JSON.stringify(data), cache:'no-store', signal:AbortSignal.timeout(15000)})
  const raw = await res.text()
  let body
  try { body = JSON.parse(raw) } catch { body = raw }
  const instance = res.headers.get('X-Product-Instance')
  const row = document.createElement('details')
  const title = document.createElement('summary')
  title.textContent = method+' /api/'+path+' · '+res.status+' · '+Math.round(performance.now()-start)+' ms'
  const pre = document.createElement('pre')
  pre.textContent = JSON.stringify({登录用户:user?.userId,请求:data,商品实例:instance||undefined,响应:body},redact,2)
  row.append(title,pre)
  const log = el('log')
  if (!log.children.length) log.textContent = ''
  if (log.firstElementChild) log.firstElementChild.open = false
  log.prepend(row)
  row.open = true
  log.parentElement.scrollTop = 0
  if (!res.ok) throw Error(body?.message || 'HTTP '+res.status+'，请查看响应')
  return {body,instance}
}
async function account(prefix,nickname) {
  const credentials = {studentId:prefix+Date.now(),password:crypto.randomUUID()}
  await api('users',null,{...credentials,nickname})
  return (await api('auth/login',null,credentials)).body
}
const steps = [
  ['注册并登录卖家和买家',async()=>{
    seller ??= await account('S','教材卖家')
    buyer ??= await account('B','教材买家')
    return '卖家 #'+seller.userId+'　买家 #'+buyer.userId
  }],
  ['卖家发布教材',async()=>{
    product = (await api('products',seller,{title:'微服务开发教材 '+batch,price:28,category:'TEXTBOOK',conditionLevel:'GOOD',sellerId:seller.userId})).body
    return '商品 #'+product.id+' 已发布，等待审核。'
  }],
  ['审核上架',async()=>{
    product = (await api('products/'+product.id+'/approve',seller,{})).body
    return '商品已上架。可以连续查询，观察两个副本。'
  }],
  ['买家下单',async()=>{
    order = (await api('purchases',buyer,{productId:product.id})).body
    product = (await api('products/'+product.id,buyer)).body
    return '已预留，请面交后确认。'
  }],
  ['确认收货',async()=>{
    await api('purchases/'+order.id+'/confirm',buyer,{})
    product = (await api('products/'+product.id,buyer)).body
    return '已完成交易。'
  }],
  ['查询买家通知',async()=>{
    const list = (await api('notifications/'+buyer.userId,buyer)).body
    if (!list.some(n=>n.orderId===order.id&&n.type==='PURCHASE_COMPLETED')) throw Error('尚未收到本商品的通知，请稍后再查。')
    return '已收到本商品的购买通知。可再次查询副本确认售出状态。'
  }]
]
function render(busy=false) {
  buttons.forEach((b,i)=>{b.disabled=busy||i!==step;b.className=i===step?'next':''})
  el('reads').disabled=busy||!product
  el('state').textContent=product?.status||'未发布'
}
async function run(action,advance) {
  render(true)
  el('note').textContent='正在请求网关…'
  try {
    el('note').textContent=await action()
    if (advance) { step++; el("hits").textContent="" }
  } catch(e) { el('note').textContent=e.message }
  finally { render() }
}
const buttons=steps.map(([label,action],i)=>{
  const b=document.createElement('button')
  b.textContent='0'+(i+1)+'　'+label
  b.onclick=()=>run(action,true)
  el('steps').append(b)
  return b
})
el('reads').onclick=()=>run(async()=>{
  const hits=new Map()
  el('hits').textContent=''
  for(let i=0;i<6;i++){
    const {instance,body}=await api('products/'+product.id,buyer)
    if(!instance) throw Error('响应缺少实例标识，请检查商品服务版本。')
    const key=instance+' · '+body.status
    hits.set(key,(hits.get(key)||0)+1)
    el('hits').innerText=Array.from(hits,([k,v])=>k+' × '+v).join('\n')
  }
  return '以上为实际响应的容器和状态，单次采样不保证均分。'
})
render()
