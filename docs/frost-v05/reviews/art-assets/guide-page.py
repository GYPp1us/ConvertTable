"""Build the searchable companion to the exact native in-book catalog.
It is a projection of the accepted BIO table; it does not replace gameplay state.
"""
from pathlib import Path
import argparse,json
from edition import listing,HERE,ROOT
def build(out,viewer):
    data=json.loads((ROOT/'art-src/ui/guide-catalog.json').read_text())
    cards={c['url']:c['id'] for c in listing()}
    for p in data['pools']:
        p['plate']=cards['ui/plates/book-catalog-'+p['pool']+'.png']
        p['plate2']=cards['ui/plates/book-catalog-'+p['pool']+'-2x.png']
    a=(HERE/'guide-template.html').read_text().replace('__GUIDE__',json.dumps(data,ensure_ascii=False,separators=(',',':'))).replace('__VIEWER__',viewer)
    out.parent.mkdir(parents=True,exist_ok=True);out.write_text(a)
if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('--out',type=Path,required=True);p.add_argument('--viewer',default='../renders/index.html');a=p.parse_args();build(a.out,a.viewer)
