"""Lokale UI-Tests mit synthetischen Ergebnissen in Chromium. Kein Netzwerkzugriff."""
from pathlib import Path
import os
from playwright.sync_api import sync_playwright
base = Path(__file__).resolve().parents[1]
screens = base / 'build/screens'
screens.mkdir(exist_ok=True,parents=True)
html = (base / 'app/src/main/assets/screen.html').read_text(encoding="UTF-8")
errors=[]
meta=dict(state='current',installed='1.4.0',automatic=True,notify=False,checked='26.12. · 12:15',message='')
idle=dict(epoch=1,profile='Zuhause',profiles=['Zuhause','Büro'],logos=True,web=True,update=meta,dark=False,state='idle' ,ip='192.168.178.42',network='192.168.178.0/24',cidr='192.168.178.0/24',
          router='192.168.178.1',limited=False,total=253,count=0,time='',rows=[],offline='',
          note='',denied=False,slow=False,names=False,localDns=True)
busy=dict(idle,state='running',count=81,time='10:07')
rows=[dict(ip='192.168.178.'+str(ip),name=name,us=us,router=ip==1)
      for ip,name,us in [(1,'fritz.box',1220),(13,'Drucker.fritz.box',3950),
                         (31,'',2370),(50,'werkstatt.fritz.box',10300),(125,'',916),(137,'',7930)]]
for r in rows:
    r.update(detected=True,urls=[],favorite=False,model='',manual='',alias='',service='',mesh='',customMesh='',shortcut='')
rows[0].update(service='FRITZ!Box 7590 AX',model='FRITZ!Box 7590 AX',mesh='http://192.168.178.1/?lp=netMesh',
               urls=['https://192.168.178.1/','http://192.168.178.1/'],shortcut='https://192.168.178.1/')
rows[1].update(service='Bürodrucker',model='Brother Laser 25',favorite=True,fresh=True)
rows[2].update(service='CM DryVent',model='ESP32-S3',us=-1,urls=['http://192.168.178.31:8080/'],shortcut='http://192.168.178.31:8080/')
rows[3].update(alias='CM StepControl',favorite=True,detected=False,us=-1,manual='http://192.168.178.50/start',
               shortcut='http://192.168.178.50/start')
done=dict(busy,state='done',count=253,rows=rows,names=True,gatewayDetails=rows[0])
offline=dict(idle,ip='',router='',total=0,localDns=False,offline='Verbinde dein Smartphone mit einem WLAN.')
with sync_playwright() as pw:
    browser=pw.chromium.launch(executable_path=os.getenv("CHROMIUM_BIN"),headless=True,args=['--no-sandbox'])
    pg=browser.new_page(viewport=dict(width=393,height=820),has_touch=True,is_mobile=True)
    pg.on("pageerror",lambda e: errors.append(str(e)))
    pg.on("request",lambda req:errors.append("Externe Anfrage "+req.url))
    pg.set_content(html.replace('/* EMBED_BRANDS */',(base/'app/src/main/assets/brands.js').read_text(encoding='UTF-8')))
    pg.evaluate("""() => {window.actions=[]; window.Scanner={};
    for (const k of ['profile','backup','logos','routerSync','favorite','saveDevice','openDevice','wifi','copy','start','stopScan','options','theme','external','checkUpdates','downloadUpdate','installUpdate','autoUpdates','notifyUpdates','permission','exportCsv'])
        window.Scanner[k]=(...args)=>actions.push([k,...args]);}""")
    def show(m, image=None):
        pg.evaluate("m=>showLan(m)",m)
        if image: shot(image)
    def shot(title):
        pg.screenshot(path=str(screens/(title+'.png')))
    def click(id, action=None):
        pg.locator('#'+id).click(timeout=1800)
        if action: assert pg.evaluate("actions[actions.length-1]")==action,(id,action)
    def fits():
        assert pg.evaluate("document.body.scrollWidth<=window.innerWidth"), 'Überbreite'
    show(idle,'home')
    click('own',['copy',idle['ip']]);click('gateway',['copy',idle['router']])
    click('primary',['start'])
    show(busy,'scan')
    assert pg.is_disabled('#download') and pg.is_disabled('#slow')
    click('primary',['stopScan'])
    show(dict(busy,state='stopped'))
    assert 'Gestoppt' in pg.inner_text('#info')
    show(done,'results')
    assert pg.locator('#rows li').count()==len(rows)
    click('download',['exportCsv'])
    pg.locator('#rows li .copyIp').nth(1).click()
    assert pg.evaluate("actions[actions.length-1]")==['copy',rows[1]['ip']]
    click('search')
    pg.fill('#query','dRucKer')
    assert pg.locator('#rows li').count()==1
    pg.fill('#query','178.13')
    assert pg.locator('#rows li').count()==2
    pg.fill('#query','keine Treffer')
    assert pg.is_visible('#empty') and pg.locator('#rows li').count()==0
    assert pg.evaluate("closeLayer()")
    assert pg.locator('#rows li').count()==len(rows)
    click('webOnly')
    assert pg.locator('#rows li').count()==3
    assert 'Webdienst gemeldet' in pg.inner_text('#rows') and 'Gespeichert' in pg.inner_text('#rows')
    pg.locator('#rows .webLink').first.click()
    assert pg.evaluate('actions.pop()')==['openDevice',1,rows[0]['ip'],rows[0]['shortcut']]
    click('stars')
    assert pg.locator('#rows li').count()==2
    pg.locator('#rows .star').first.click()
    assert pg.evaluate("actions.pop()")==['favorite',1,rows[1]['ip'],False]
    click('all')
    click('openRouter');shot('router')
    assert pg.locator('#links .address').count()==2
    click('mesh',['openDevice',1,rows[0]['ip'],rows[0]['mesh']])
    click('copyDetail',['copy',rows[0]['ip']])
    pg.fill('#meshUrl','/mesh')
    click('saveDevice',['saveDevice',1,rows[0]['ip'],'',False,'','/mesh',False,'','',''])
    pg.evaluate('savedDevice("")')
    assert pg.is_visible('#pageScan')
    click('search')
    for query in ['ESP32','DryVent','StepControl','Laser 25']:
        pg.fill('#query',query)
        assert pg.locator('#rows li').count()==1
    click('clear')
    pg.locator('#rows li .details').nth(2).click();shot('device')
    assert 'ESP32-S3' in pg.inner_text('#identity')
    pg.fill('#alias','Trockenraum')
    pg.fill('#manual','https://192.168.178.31:8443/')
    click('fave')
    show(dict(done,dark=True))
    assert pg.input_value('#alias')=='Trockenraum'
    click('saveDevice',['saveDevice',1,rows[2]['ip'],'Trockenraum',True,'https://192.168.178.31:8443/','',False,'','',''])
    pg.evaluate('savedDevice("Andere IP")')
    assert pg.is_visible('#saveError')
    assert pg.evaluate("closeLayer()")
    pg.locator('#rows li .details').nth(3).click()
    click('forget')
    click('forget',['saveDevice',1,rows[3]['ip'],'',False,'','',False,'','',''])
    pg.evaluate('savedDevice("")')
    click('addDevice')
    pg.fill('#addIp','192.168.178.51')
    pg.fill('#alias','Radio')
    click('saveDevice',['saveDevice',1,'192.168.178.51','Radio',True,'','',True,'','',''])
    pg.evaluate('savedDevice("")')
    pg.locator('#rows li .details').nth(4).click()
    for scheme in ['Https','Http']:
        click('try'+scheme,['openDevice',1,rows[4]['ip'],scheme.lower()+'://'+rows[4]['ip']+'/'])
    show(dict(done,epoch=3))
    assert pg.is_hidden('#editor')
    show(dict(done,rows=[rows[3]]))
    assert pg.is_disabled('#download')
    show(dict(done,rows=[dict(rows[0],service='<img src=x onerror=alert()>',model='<iframe>')]))
    pg.locator('#rows li .details').first.click()
    assert pg.locator('img,iframe').count()==0
    click('closeEdit')
    show(done)
    detail=dict(rows[2],first=1788702200000,last=1798221600000,group="Smart Home",note="Lüftung Keller",saved=True,
                brand="cm",mac="02:00:00:12:34:56",parent="FRITZ!Repeater",parentIp=rows[3]['ip'],mbps=144,connection='WLAN',
                active=True,fromRouter=True,reserved=True)
    radiator=dict(rows[3],alias='Repeater Flur',manufacturer='FRITZ!',model='FRITZ!Repeater 1200 AX',
                  detected=True,active=True,connection='LAN',mbps=1000,parentIp=rows[0]['ip'],fromRouter=True)
    printer=dict(rows[1],active=False,detected=False,last=1798210600000,fromRouter=True,fresh=False,us=-1,group='Büro')
    devices=[dict(rows[0],fromRouter=True),printer,detail,radiator]
    m=dict(done,rows=devices,meshData=dict(router='FRITZ!Box 7590 AX',time=1798221600000,warning='',reserved=[detail['ip']]))
    show(m)
    assert pg.locator('#rows svg.deviceBadge').count()==4
    click('moreFilters')
    pg.select_option('#presence',value='miss')
    assert pg.locator('#rows li').count()==1 and 'Offline' in pg.inner_text('#rows')
    pg.select_option('#presence',value='active')
    pg.select_option('#groupFilter',value='Smart Home')
    assert pg.locator('#rows li').count()==1
    pg.locator('.details').first.click()
    assert pg.input_value('#deviceNote')=='Lüftung Keller'
    assert 'Mbit/s' in pg.inner_text('#facts') and 'Erstmals' in pg.inner_text('#facts')
    shot('history')
    pg.select_option('#brand',value='samsung')
    pg.fill('#group','Test')
    click('saveDevice',['saveDevice',1,detail['ip'],'',False,'','',False,'samsung','Test','Lüftung Keller'])
    pg.evaluate('savedDevice("")')
    assert pg.evaluate('closeLayer()')
    click('meshTab');shot('mesh')
    assert pg.locator('#topology button').count()==4
    assert pg.locator('#topology .branch .branch button').count()==1
    assert 'Ohne Zuordnung' in pg.inner_text('#topology')
    assert detail['ip'] in pg.inner_text('#reservedList')
    pg.locator('#topology .branch .branch button').click()
    assert pg.is_visible('#editor')
    click('closeEdit')
    click('routerSync',['routerSync',1])
    show(dict(m,routerBusy=True,routerStatus="Teste …"))
    assert 'abbrechen' in pg.inner_text('#routerSync')
    show(dict(m,rows=[dict(devices[0]),dict(detail,parentIp=detail['ip'])]))
    assert pg.locator('#topology button').count()==2
    show(done)
    click('options');shot('settings')
    click('logos',['logos',False])
    show(dict(done,logos=False));click('scanTab')
    assert pg.locator('#rows .deviceBadge svg').count()==0
    click('profilesQuick')
    pg.select_option('#profile',value='Büro')
    assert pg.evaluate('actions.pop()')==['profile',1,'select','Büro']
    click('createProfile')
    pg.fill('#profileName','Werkstatt')
    click('saveName',['profile',1,'create','Werkstatt'])
    click('cancelName')
    click('renameProfile')
    click('saveName',['profile',1,'rename','Zuhause'])
    click('cancelName')
    click('deleteProfile',['profile',1,'delete',''])
    click('clearHistory',['profile',1,'clear',''])
    click('backup',['backup',False]);click('restore',['backup',True])
    show(done)
    click('slow',['options',True,True,True]);click('names',['options',True,False,True]);click('webSearch',['options',True,False,False])
    click('night',['theme',True]);click('aboutTab');shot('about')
    for key in ['author','github','donate']: click(key,['external',key])
    click('history')
    assert pg.is_visible('#changelog')
    click('updates');shot('updates')
    click('check',['checkUpdates'])
    click('notify',['notifyUpdates',True])
    click('automatic',['autoUpdates',False])
    show(dict(done,update=dict(meta,state='error',automatic=False,message='Keine Verbindung')))
    assert pg.is_disabled('#notify') and pg.is_visible('#updateMsg')
    show(dict(done,update=dict(meta,state='checking')))
    assert pg.is_disabled('#check')
    click('scanTab');click('theme',['theme',True]);show(dict(done,dark=True),'dark')
    adv=dict(meta,state='available',version='1.4.1',notes='<img src=x onerror=alert()>')
    show(dict(done,update=adv))
    click('banner');assert pg.locator('#versionNotes img').count()==0
    click('apply',['downloadUpdate'])
    show(dict(done,update=dict(adv,state='downloading')))
    assert pg.is_disabled('#apply')
    show(dict(done,update=dict(adv,state='ready',canInstall=True)))
    click('apply',['installUpdate'])
    show(dict(busy,update=dict(adv,state='ready')))
    assert pg.is_disabled('#apply')
    click('scanTab')
    show(dict(idle,update=dict(meta,open=True)))
    assert pg.is_visible('#pageUpdates')
    assert pg.evaluate("closeLayer()")

    show(offline,'offline')
    assert not pg.is_visible('#pair')
    click('primary',['wifi'])
    show(dict(idle,denied=True,note='Lokaler Zugriff fehlt.'))
    click('permission',['permission'])
    show(dict(idle,total=0,cidr=idle['ip']+'/32'))
    assert pg.is_disabled('#primary')
    for w,h in [(320,570),(360,675),(393,820),(432,900),(600,900),(800,360)]:
        pg.set_viewport_size(dict(width=w,height=h))
        for st in (idle,offline,busy,done):
            show(st);fits()
        if w==320: shot('mini')
        click('openRouter');fits()
        assert pg.evaluate("closeLayer()")
        click('addDevice');fits()
        assert pg.evaluate("closeLayer()")
        show(dict(done,rows=[dict(ip='192.168.255.254',name='x'*253,us=1499900,router=False)],
                  ip='192.168.255.252',router='192.168.255.253',cidr='192.168.255.0/24',limited=True,network='192.168.0.0/16'))
        fits()
        show(m);click('meshTab');fits()
        for button in ['aboutTab','options','updates']:
            click(button);fits()
        assert pg.evaluate("closeLayer()")
    browser.close()
    assert not errors,errors
    print('UI OK (6 Displaygrößen, 0 Netzwerkanfragen, simulierte Android-Schnittstelle)')
