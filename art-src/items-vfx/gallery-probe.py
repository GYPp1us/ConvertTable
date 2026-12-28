#!/usr/bin/env python3
"""Exercise the private, portable gallery at phone/desktop width, using its actual controls and original PNG bytes."""
import argparse,hashlib,json
from pathlib import Path
from playwright.sync_api import sync_playwright
from PIL import Image
H=Path(__file__).resolve().parent;P=argparse.ArgumentParser(description=__doc__)
P.add_argument('--root',type=Path,default=H.parents[1]);P.add_argument('--chrome',required=True);P.add_argument('--receipt',type=Path);a=P.parse_args()
root=a.root.resolve();pagepath=root/'docs/frost-v05/art-previews/renders/items/index.html';res=root/'src/main/resources/assets/convert_table';records=[]
with sync_playwright() as pw:
    browser=pw.chromium.launch(executable_path=a.chrome,headless=True,args=['--no-sandbox','--disable-dev-shm-usage'])
    for w,h in [(1440,900),(390,844)]:
        page=browser.new_page(viewport={'width':w,'height':h},reduced_motion='reduce');errors=[];page.on('pageerror',lambda e:errors.append(str(e)));page.goto(pagepath.as_uri())
        page.locator('[href="#particles"]').click();region=page.locator('[data-motion]');assert region.is_visible()
        assert region.locator('button').get_attribute('aria-pressed')=='false'
        sel=region.locator('select');slider=region.locator('input')
        groups=sel.locator('option').evaluate_all('xs=>xs.map(x=>x.value)');checked=0
        for g in groups:
            sel.select_option(g);frames=json.loads((res/'particles'/(g+'.json')).read_text())['textures'];assert slider.get_attribute('max')==str(len(frames)-1)
            for i,f in enumerate(frames):
                slider.focus();slider.press('Home')
                for _ in range(i):slider.press('ArrowRight')
                got=region.locator('canvas').evaluate_all("xs=>xs.map(x=>Array.from(x.getContext('2d').getImageData(0,0,8,8).data))")
                want=Image.open(res/'textures/particle'/(f.split(':')[1]+'.png')).convert('RGBA').tobytes()
                assert all(bytes(col)==want for col in got) and region.locator('output').text_content()==f'{i+1} / {len(frames)}';checked+=1
        btn=region.locator('button');btn.focus();btn.press('Enter');assert btn.get_attribute('aria-pressed')=='true'
        first=slider.input_value();page.wait_for_function("v=>document.querySelector('[data-motion] input').value!==v",arg=first,timeout=2000)
        btn.press('Space');assert btn.get_attribute('aria-pressed')=='false'
        for im in page.locator('figure img').all():im.scroll_into_view_if_needed();im.evaluate("x=>x.decode()")
        assert page.locator('figure img').count()==7
        assert page.evaluate('document.documentElement.scrollWidth<=innerWidth') and not errors,errors
        download=page.locator('a[download]').get_attribute('href');digest=hashlib.sha256((pagepath.parent/download).read_bytes()).hexdigest()
        records.append({'viewport':[w,h],'native_animation_frames_checked':checked,'same_bytes_both_backgrounds':True,'all_plates_decoded':7,'reduce_motion_static':True,'keyboard_play_pause':True,'unintended_horizontal_scroll':False,'pack_sha256':digest,'page_errors':errors});page.close()
    browser.close()
print(json.dumps(records))
if a.receipt:a.receipt.write_text(json.dumps(records,indent=2)+'\n')
