"""Optional browser smoke test. Requires Playwright for Python and a Chromium executable."""
import argparse,json
from pathlib import Path
from playwright.sync_api import sync_playwright
from climate import HERE,need
def main():
    a=argparse.ArgumentParser();a.add_argument('--chromium');a.add_argument('--output',type=Path);ns=a.parse_args()
    p=(HERE/"index.html").as_uri();checks=[]
    with sync_playwright() as w:
        b=w.chromium.launch(executable_path=ns.chromium,headless=True,args=['--disable-dev-shm-usage','--no-sandbox','--disable-gpu'])
        for width,height in ((1280,820),(390,844)):
            page=b.new_page(viewport={'width':width,'height':height});errs=[];page.on('pageerror',lambda e:errs.append(str(e)))
            page.goto(p); need(page.locator('#list button').count()==57,"initial list")
            need(page.locator('#detail h2').inner_text()=='樱花树林','default habitat')
            page.locator('#zone').select_option('cave');need(page.locator('#list button').count()==5,'zone')
            page.locator('#pool').select_option('chasm');need(page.locator('#list button').count()==3,'pool')
            page.get_by_role('button',name='深暗之域').click();need('cobbled_deepslate' in page.locator('#detail').inner_text(),'deep-dark key')
            page.locator('#q').fill('无此生态');need('没有匹配' in page.locator('#detail').inner_text(),'no match')
            page.goto(p+'#warm_ocean');page.wait_for_function("document.getElementById('detail').innerText.includes('pufferfish')")
            page.locator('#q').fill('cherry');need(page.locator('#list button').count()==1,'id search')
            need(page.evaluate('document.documentElement.scrollWidth <= innerWidth'),'horizontal overflow')
            need(not errs,errs);checks.append({'viewport':[width,height],'catalog':57,'cave':5,'deep_pool':3,'passed':['default','click','empty','permalink','id-search','width','no-js-errors']});page.close()
        version=b.version;b.close()
    r={'chromium':version,'engine':'Chromium DOM functional checks using real controls','viewports':checks}
    if ns.output:ns.output.write_text(json.dumps(r,indent=2)+'\n',encoding="utf-8")
    print(json.dumps(r,ensure_ascii=False))
if __name__=='__main__':main()
