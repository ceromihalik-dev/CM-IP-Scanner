"""Lokale UI-Tests mit synthetischen Ergebnissen in Chromium. Kein Netzwerkzugriff."""
from pathlib import Path
import os
from playwright.sync_api import sync_playwright
base = Path(__file__).resolve().parents[1]
screens = base / 'build/screens'
screens.mkdir(exist_ok=True,parents=True)
html = (base / 'app/src/main/assets/screen.html').read_text(encoding="UTF-8")
errors=[]
meta=dict(state='current',installed='1.1.0',automatic=True,notify=False,checked='26.12. · 12:15',message='')
idle=dict(update=meta,dark=False,state='idle' ,ip='192.168.178.42',network='192.168.178.0/24',cidr='192.168.178.0/24',
          router='192.168.178.1',limited=False,total=253,count=0,time='',rows=[],offline='',
          note='',denied=False,slow=False,names=False,localDns=True)
busy=dict(idle,state='running',count=81,time='10:07')
rows=[dict(ip='192.168.178.'+str(ip),name=name,us=us,router=ip==1)
      for ip,name,us in [(1,'fritz.box',1220),(13,'Drucker.fritz.box',3950),
                         (31,'',2370),(50,'werkstatt.fritz.box',10300),(125,'',916),(137,'',7930)]]
done=dict(busy,state='done',count=253,rows=rows,names=True)
offline=dict(idle,ip='',router='',total=0,localDns=False,offline='Verbinde dein Smartphone mit einem WLAN.')
with sync_playwright() as pw:
    browser=pw.chromium.launch(executable_path=os.getenv("CHROMIUM_BIN"),headless=True,args=['--no-sandbox'])
    pg=browser.new_page(viewport=dict(width=393,height=820),has_touch=True,is_mobile=True)
    pg.on("pageerror",lambda e: errors.append(str(e)))
    pg.on("request",lambda req:errors.append("Externe Anfrage "+req.url))
    pg.set_content(html)
    pg.evaluate("""() => {window.actions=[]; window.Scanner={};
    for (const k of ['wifi','copy','start','stopScan','options','theme','external','checkUpdates','downloadUpdate','installUpdate','autoUpdates','notifyUpdates','permission','exportCsv'])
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
    pg.locator('#rows li button').nth(1).click()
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
    click('options');shot('settings');click('slow',['options',True,True]);click('names',['options',True,False])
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
    adv=dict(meta,state='available',version='1.2.0',notes='<img src=x onerror=alert()>')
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
        show(dict(done,rows=[dict(ip='192.168.255.254',name='x'*253,us=1499900,router=False)],
                  ip='192.168.255.252',router='192.168.255.253',cidr='192.168.255.0/24',limited=True,network='192.168.0.0/16'))
        fits()
        for button in ['aboutTab','options','updates']:
            click(button);fits()
        assert pg.evaluate("closeLayer()")
    browser.close()
    assert not errors,errors
    print('UI OK (6 Displaygrößen, 0 Netzwerkanfragen, simulierte Android-Schnittstelle)')
