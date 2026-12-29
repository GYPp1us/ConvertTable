"""Add the engineering appendix to a compact neutral gallery; no network assets."""
import argparse,base64,csv,html,json,shutil
from pathlib import Path
from PIL import Image
from edition import ROOT,HERE,VIEW
def main():
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('site',type=Path);a=p.parse_args()
    site=a.site;dest=site/'audit';dest.mkdir(parents=True,exist_ok=True)
    e=HERE/'evidence'
    for f in sorted(e.glob('fin-*.json')):shutil.copyfile(f,dest/f.name)
    for f in (e/'fin-54-spots.tsv',e/'fin-all-printed-lines.tsv'):
        with f.open(newline='') as fi,(dest/(f.stem+'.csv')).open('w',newline='') as fo:
            csv.writer(fo).writerows(csv.reader(fi,delimiter='\t'))
    for name,src,box in [
       ('seals','book-3.png',(82,31,358,219)),
       ('range','book-catalog-bloom.png',(82,31,358,219)),
       ('staff',None,(94,210,468,350))]:
        f=(VIEW/'ui/plates'/src) if src else (VIEW/'items/04-hover.png')
        im=Image.open(f).convert('RGB');im.crop(box).save(dest/(name+'.png'),optimize=True)
    proof=json.loads((e/'fin-print.json').read_text());meta=json.loads((e/'fin-archive.json').read_text())
    template=(HERE/'fin-report.html').read_text()
    vals={'@contrast':f"{proof['worst_observed_adjacent']:.3f}",'@lines':str(proof['printed_lines_at_both_scales']),'@strokes':f"{proof['actual_stroke_pixels']:,}",'@edges':f"{proof['observed_edge_pairs']:,}",'@pack':base64.b64encode((HERE/'frost-merged-preview.zip').read_bytes()).decode('ascii'),'@hash':meta['sha256']}
    for k,v in vals.items():template=template.replace(k,v)
    (site/'report.html').write_text(template)
if __name__=='__main__':main()
