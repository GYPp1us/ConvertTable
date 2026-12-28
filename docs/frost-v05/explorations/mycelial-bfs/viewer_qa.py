"""Optional local file-render QA with Chromium + Playwright. No browser account is required."""
import argparse,json
from pathlib import Path
from playwright.sync_api import sync_playwright
HERE=Path(__file__).resolve().parent
p=argparse.ArgumentParser();p.add_argument('--out',type=Path,required=True);p.add_argument('--chromium',default='/usr/bin/chromium')
a=p.parse_args()
with sync_playwright() as pw:
 b=pw.chromium.launch(executable_path=a.chromium,args=['--no-sandbox','--disable-dev-shm-usage','--disable-background-networking'])
 rows=[]
 for width,height in [(390,844),(1280,800)]:
  page=b.new_page(viewport={'width':width,'height':height},reduced_motion='reduce');errors=[]
  page.on('pageerror',lambda e:errors.append(str(e)))
  page.goto((HERE/'delivery/index.html').as_uri());page.locator('[data-set=closed]').click()
  page.locator('#time').focus();page.keyboard.press('End');closed=page.locator('#reach').inner_text()
  page.locator('[data-set=gap]').click();opened=page.locator('#reach').inner_text()
  page.locator('[data-set=two]').click();competing=page.locator('#reach').inner_text()
  page.locator('summary').first.click()
  overflow=page.evaluate('document.documentElement.scrollWidth-innerWidth')
  assert overflow==0 and not errors and '尚未到达／尚未到达／尚未到达' in closed and '左侧核心' in opened and closed!=competing
  rows.append(dict(width=width,height=height,overflow=overflow,errors=errors,closed=closed,opened=opened,competing=competing,keyboardEnd=page.locator('#clock').inner_text()))
  page.close()
 b.close()
a.out.write_text(json.dumps(rows,ensure_ascii=False,indent=2)+'\n')
