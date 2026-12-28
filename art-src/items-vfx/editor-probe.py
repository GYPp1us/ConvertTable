#!/usr/bin/env python3
"""Open three authoring projects with an installed Blockbench web build, offline.
No external requests. Requires Playwright and a local Chromium binary."""
from pathlib import Path
import json,argparse,mimetypes
from urllib.parse import urlparse,unquote
from playwright.sync_api import sync_playwright
H=Path(__file__).resolve().parent
P=argparse.ArgumentParser(description=__doc__);P.add_argument('--editor',required=True,type=Path);P.add_argument('--chrome',required=True);P.add_argument('--receipt',type=Path);a=P.parse_args();dist=a.editor.resolve()
evidence=[]
with sync_playwright() as pw:
    br=pw.chromium.launch(executable_path=a.chrome,headless=True,args=['--no-sandbox','--disable-dev-shm-usage','--use-gl=angle','--use-angle=swiftshader','--enable-unsafe-swiftshader'])
    def route(r):
        u=urlparse(r.request.url)
        if u.netloc!='vfx-editor.test':r.abort();return
        f=(dist/unquote(u.path.lstrip('/') or 'index.html')).resolve()
        if f.is_relative_to(dist) and f.is_file():r.fulfill(path=str(f),content_type=mimetypes.guess_type(str(f))[0] or 'application/octet-stream')
        else:r.fulfill(status=404,body='')
    for f in sorted((H/'blockbench').glob('*.bbmodel')):
        s=json.loads(f.read_text());page=br.new_page(viewport={'width':960,'height':700});page.route('**/*',route);page.goto('http://vfx-editor.test/',wait_until='domcontentloaded');page.wait_for_function("typeof Codecs !== 'undefined' && Blockbench.setup_successful",timeout=40000)
        page.evaluate("s => Codecs.project.load(s,{path:s.name+'.bbmodel',name:s.name+'.bbmodel'})",s)
        page.wait_for_function('Texture.all.length===1 && Texture.all[0].width===16 && Texture.all[0].height===16 && Texture.all[0].error===0',timeout=10000)
        d=page.evaluate("""()=>({version:Blockbench.version,format:Format.id,texture:[Texture.all[0].width,Texture.all[0].height],bones:Group.all.map(x=>x.name),cubes:Cube.all.map(x=>({name:x.name,from:[...x.from],to:[...x.to],faces:Object.values(x.faces).filter(q=>q.texture!=null).length})),compiled:Codecs.java_block.compile({raw:true})})""")
        assert d['format']=='java_block' and len(s['elements'])==len(d['cubes'])==len(d['compiled']['elements'])
        target={q['name']:q for q in s['elements']}
        for el in d['cubes']:
            orig=target[el['name']]
            assert all(abs(x-y)<.001 for k in ('from','to') for x,y in zip(orig[k],el[k])) and el['faces']==6
        if f.stem=='adventus_faeda':assert sorted(d['bones'])==['body','orbit']
        evidence.append({'name':f.stem,'version':d['version'],'format':d['format'],'texture':d['texture'],'bones':d['bones'],'cuboids':len(d['cubes']),'all_six_faces_bound':True,'native_java_export_count_matches':True});page.close()
    br.close()
print(json.dumps(evidence))
if a.receipt:a.receipt.write_text(json.dumps(evidence,indent=2)+'\n')
