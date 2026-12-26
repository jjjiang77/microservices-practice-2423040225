"""从本地工程生成 VS Code 跳转表。只导出指定方法的位置和片段。"""
import json
from pathlib import Path
root = Path(__file__).resolve().parents[1]
targets = {
    'DemoResetController':' resetDemo(', 'ProductRepository.resetSold':' resetSold(',
    'UserService.register':' register(', 'AuthController':' login(',
    'AuthGlobalFilter':' filter(', 'AuthService':' login(', 'UserController':' register(',
    'UserService':' getById(', 'ProductController':' getById(', 'ProductService':' purchase(',
    'ProductRepository':' lockProduct(', 'UserClient':' findById(', 'ProductClient':' purchase(',
    'PurchaseService.change':'public Order change(', 'PurchaseService.detail':'public Order detail(', 'PurchaseService.list':'public List<Order> list(',
    'PurchaseController':' purchase(', 'PurchaseService':' purchase(',
    'PurchaseEventPublisher':' publish(', 'PurchaseCompletedListener':' onPurchaseCompleted(',
    'NotificationController':' byUser(', 'ProductService.publish':' publish(',
    'ProductService.approve':' changeListing(', 'ProductService.search':' search('
}
links={}
for key, pattern in targets.items():
    path, = (root/'services').glob('*/src/main/java/**/'+key.split('.')[0]+'.java')
    line = next(i for i,s in enumerate(path.read_text().splitlines(),1) if pattern in s)
    links[key]=[str(path.relative_to(root)),line]
cfg=root/'services/gateway-service/src/main/resources/application.yml'
links['Gateway']=[str(cfg.relative_to(root)),next(i for i,s in enumerate(cfg.read_text().splitlines(),1) if 'routes:' in s)]
for name in ['user','product','purchase','notification']:
    for suffix in ['service','health']:
        target=name+'-'+suffix
        links[target]=[str(cfg.relative_to(root)),next(i for i,s in enumerate(cfg.read_text().splitlines(),1) if '- id: '+target in s)]
for name in ['orders','orderDetail','resetDemo','auth','load','latestRound','productsBy','openItem','detail','go','setUser','goods','publish','prepare','account']:
    path=root/'frontend/market.js'
    line=next(i for i,s in enumerate(path.read_text().splitlines(),1) if 'function '+name+'(' in s)
    links[name]=['frontend/market.js',line]

path=root/'frontend/inspector.js'
for name in ['probe','health']:
    links[name]=['frontend/inspector.js',next(i for i,s in enumerate(path.read_text().splitlines(),1) if 'function '+name+'(' in s)]
# 仅采集选定方法，避免把其他配置或密钥带到投屏页面。
import textwrap
snippets={}
for key,(file,line) in links.items():
    rows=(root/file).read_text().splitlines()
    if file.endswith('.yml'):
        block=rows[line-1:line+3]
    elif key=='ProductRepository.resetSold':
        block=rows[line-4:line+2]
        links[key][1]=line-3
    elif key == 'UserClient':
        block=rows[line-4:line+1]
        links[key][1]=line-3
    elif key in ('ProductRepository','ProductClient'):
        block=rows[line-3:line+1]
        links[key][1]=line-2
    else:
        block=[]
        for row in rows[line-1:line+50]:
            block.append(row)
            if row == ('    }' if file.endswith('.java') else '  }' if key in ('probe','health') else '}'):
                break
    snippets[key]=textwrap.dedent(chr(10).join(block))
(root/'frontend/source-map.json').write_text(json.dumps(dict(root=str(root),links=links,snippets=snippets),ensure_ascii=False))
