"""Exercise the static reading edition locally with Chromium/Playwright. Optional dev check."""
import argparse, json
from pathlib import Path
from playwright.sync_api import sync_playwright

def main():
    p=argparse.ArgumentParser();p.add_argument('--chromium',default='/usr/bin/chromium');p.add_argument('--out',type=Path);a=p.parse_args()
    root=Path(__file__).resolve().parents[1];results=[]
    with sync_playwright() as pw:
        browser=pw.chromium.launch(headless=True,executable_path=a.chromium,args=['--no-sandbox','--disable-dev-shm-usage'])
        for width,height in [(1280,840),(390,844)]:
            page=browser.new_page(viewport={'width':width,'height':height},reduced_motion='reduce');errors=[];page.on('pageerror',lambda e:errors.append(str(e)))
            page.goto((root/'index.html').as_uri());page.wait_for_selector('tr[data-search]')
            def shown():return page.locator('tr[data-search]:visible').count()
            assert shown()==57
            if a.out:
                a.out.mkdir(exist_ok=True,parents=True);page.screenshot(path=str(a.out/('atlas-'+str(width)+'.png')))
            page.locator('#query').fill('樱花');assert any('cherry_grove' in s for s in page.locator('tr[data-search]:visible').all_inner_texts())
            page.locator('#zone').select_option('cave');assert shown()==0 and '没有匹配' in page.locator('#count').inner_text()
            page.locator('#query').fill('diamond');assert shown()>=1 and page.locator('tr[data-search]:visible').all_inner_texts()
            page.locator('#query').fill('');page.locator('#zone').select_option('');assert shown()==57
            page.locator('#area').fill('512');assert '6.25' in page.locator('#time').inner_text()
            page.locator('#lux').select_option('3');assert '4.81' in page.locator('#time').inner_text()
            page.locator('#area').fill('0');assert '请输入' in page.locator('#time').inner_text()
            page.locator('#architecture summary').focus();page.keyboard.press('Enter');assert page.locator('#architecture').get_attribute('open') is not None
            overflow=page.evaluate("document.documentElement.scrollWidth - innerWidth");assert overflow<=1 and not errors,(overflow,errors)
            results.append({'viewport':[width,height],'actual_rows':57,'search':'cherry_grove','zero_state':True,'ore_lookup':True,'linear_budget':True,'invalid_input':True,'keyboard_open':True,'reduced_motion':True,'horizontal_overflow_px':overflow,'page_errors':errors});page.close()
        browser.close()
    print(json.dumps(results,ensure_ascii=False,indent=2))
if __name__=='__main__':main()
