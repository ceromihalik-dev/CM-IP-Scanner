"""Lokale Tests der Erkennung und der eingebetteten SVGs in Chromium mit Playwright."""
from pathlib import Path
import os
from playwright.sync_api import sync_playwright

script = (Path(__file__).resolve().parents[1] / "app/src/main/assets/brands.js").read_text(encoding="UTF-8")
errors = []
with sync_playwright() as pw:
    browser = pw.chromium.launch(executable_path=os.getenv("CHROMIUM_BIN"), headless=True, args=['--no-sandbox'])
    page = browser.new_page(viewport={"width": 360, "height": 640})
    page.on("pageerror", lambda e: errors.append(str(e)))
    page.on("console", lambda m: errors.append(m.text) if m.type == 'error' else None)
    page.on("request", lambda r: errors.append("Externe Anfrage " + r.url))
    page.set_content("""<style>.device{display:flex;width:38px;height:38px;border-radius:14px}
                    .icon{fill:none;stroke:currentColor;width:20px;height:20px;}</style>""")
    # Entspricht der Einbettung im Android-WebView.
    assert '</script' not in script.lower()
    page.add_script_tag(content=script)
    stats = page.evaluate("""() => {
      const B=window.Brands, keys=new Set(), host=document.createElement('div');
      host.className='device';
      document.body.appendChild(host);
      let count=0, logos=0;
      function check(value,note){if(!value)throw Error(note);count++}
      for(const row of B.options){
        const {id,label}=row;
        check(!keys.has(id)&&B.has(id)&&B.label(id)===label,id+' Liste');
        keys.add(id);
        check(B.guess({manufacturer:label})===id,id+' Hersteller');
        const el=B.badge({brand:id},true);
        host.appendChild(el);
        check(el.tagName==='svg'&&el.querySelector('path'),id+' Form');
        check(el.querySelector('path').getTotalLength()>0,id+' Pfad');
        check(el.getBoundingClientRect().width===38,id+' Größe');
        check(!el.querySelector('image,style,script,foreignObject,use,a'),id+' statisch');
        check(el.getAttribute('aria-label').includes(label),id+' Vorlesetext');
        if(el.querySelector('svg')&&id!=='cm')logos++;
        el.remove();
        check(B.badge({brand:id},false).outerHTML===B.badge({},false).outerHTML,id+' aus');
      }
      check(keys.size>=35&&logos>=16,'Herstellerumfang');
      for(const [item,brand] of [
        [{name:'fritz.box'},'fritz'],
        [{manufacturer:'FRITZ!'},'fritz'],
        [{service:'FRITZ!Box 7590 AX'},'fritz'],
        [{name:'fritz.repeater.fritz.box'},'fritz'],
        [{name:'FRITZ-Repeater-1200-AX.fritz.box.'},'fritz'],
        [{name:'drucker.fritz.box'},''],
        [{name:'Buero.Fritz.Box.local'},''],
        [{service:'drucker.fritz.box (Küche)'},''],
        [{name:'workstation.apple.com'},''],
        [{name:'iPhone-von-Laura.fritz.box'},'apple'],
        [{name:'SHELLYPLUS1-ABC.local'},'shelly'],
        [{name:'Shellyson.local'},''],
        [{name:'BRW123456ABCDEF'},'brother'],
        [{model:'ESP32-C3'},'espressif'],
        [{model:'ESP8266'},'espressif'],
        [{name:'CM-DryVent',model:'ESP32-S3'},'cm'],
        [{name:'CM Radio'},'cm'],
        [{service:'CM-StepControl'},'cm'],
        [{service:'fritz',model:'box'},''],
        [{service:'ESP',model:'32'},''],
        [{model:'Canon',name:'Brother'},''],
        [{name:'Wifi',group:'Apple'},''],
        [{name:'192.168.178.1',router:true},''],
        [{name:'http://fritz.box/'},''],
        [{name:'<img src=Apple>'},''],
        [{name:'TP-Link Archer AX50'},'tplink'],
        [{name:'HPAB34CD.fritz.box'},'hp'],
        [{name:'Epson123456.local'},'epson'],
        [{name:'PC.fritz.box',manufacturer:'Samsung Electronics Co., Ltd.'},'samsung']
      ])check(B.guess(item)===brand,JSON.stringify(item)+' Erkennung '+B.guess(item));
      const automatic={service:'Galaxy S23'},manual={...automatic,brand:'canon'},hide={...automatic,brand:'none'};
      check(B.guess(manual)==='samsung'&&B.selected(manual)==='canon','Korrektur');
      check(B.selected(automatic)==='samsung'&&B.selected(hide)==='','Standard');
      check(B.badge(hide,true).outerHTML===B.badge(automatic,false).outerHTML,'pro Gerät ausschalten');
      check(B.badge({router:true},true).outerHTML===B.badge({router:true},false).outerHTML,'Router ohne Hersteller');
      for(const fake of ['constructor','__proto__','toString','<svg onload=alert()>','none','',null]){
        check(!B.has(fake)&&B.label(fake)==='','Unbekannte Auswahl');
        check(B.badge({brand:fake},true).outerHTML===B.badge({},false).outerHTML,'Fremdwert');
      }
      const symbols=new Set();
      for(const name of ['FRITZ!Box 7590','FRITZ!Repeater 1200','Drucker','iPad','Computer',
                          'IP Kamera','Smart TV','Smart Home','Galaxy S20','CM Radio','ESP32-S3','Raspberry Pi',
                          'Switch','NAS','PlayStation','Gerät']){
        const item={name},el=B.badge(item,false);
        check(!el.querySelector('svg,text'),'Deaktiviert '+name);
        const shape=el.querySelector('path');
        check(shape.getTotalLength()>0&&!symbols.has(shape.getAttribute('d')),'Gerätesymbol '+name);
        symbols.add(shape.getAttribute('d'));
      }
      check(B.kind({group:'Drucker'})==='Drucker','Gruppensymbol');
      check(B.kind({router:true,name:'Laptop'})==='Router','Router');
      return {checks:count,brands:keys.size,logos:logos,kinds:symbols.size};
    }""")
    browser.close()
    assert not errors, errors
    print("Brands OK", stats)
