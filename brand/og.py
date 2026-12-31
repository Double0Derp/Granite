#!/usr/bin/env python3
"""Draws docs/img/og.jpg, the picture shown when someone links to the site. Needs playwright."""
import base64, os
from playwright.sync_api import sync_playwright
D = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'docs')
b = lambda f: base64.b64encode(open(os.path.join(D, f), 'rb').read()).decode()
page = f'''<style>@font-face{{font-family:A;src:url(data:font/woff2;base64,{b("fonts/archivo.woff2")});font-weight:100 900;font-stretch:62% 125%}}
body{{margin:0;width:1200px;height:630px;box-sizing:border-box;padding:56px 60px;background:url(data:image/webp;base64,{b("img/slab.webp")});font-family:A;color:#1c181a;position:relative}}
h1{{margin:0;font:880 138px/.9 A;font-stretch:125%;letter-spacing:-.045em}}
p{{position:absolute;left:60px;right:60px;bottom:0;margin:0;background:#1c181a;color:#f6f1ef;padding:22px 32px;border-radius:10px 10px 0 0;font:700 32px A;font-stretch:112%}}</style>
<h1>A faster<br>Fabric server<br>in one jar.</h1><p>granitelauncher.com</p>'''
with sync_playwright() as p:
    br = p.chromium.launch(); pg = br.new_page(viewport={'width': 1200, 'height': 630}); pg.set_content(page); pg.evaluate('document.fonts.ready')
    pg.wait_for_timeout(300); pg.screenshot(path=os.path.join(D, 'img', 'og.jpg'), type='jpeg', quality=82); br.close()
