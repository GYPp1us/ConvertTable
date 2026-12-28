"""Run PackProbe against a local, checksum-verified Mojang 26.4.1 installation."""
import argparse,hashlib,json,os,subprocess,tempfile
from pathlib import Path
H=Path(__file__).resolve().parent
def main():
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('--client',required=True,type=Path);p.add_argument('--meta',required=True,type=Path);p.add_argument('--jars',required=True,nargs='+',type=Path);p.add_argument('--java',default='java');p.add_argument('--out',type=Path);a=p.parse_args()
    meta=json.loads(a.meta.read_text());sha=lambda path:hashlib.sha1(path.read_bytes()).hexdigest()
    if meta['id']!='26.4.1' or sha(a.client)!=meta['downloads']['client']['sha1'] or meta['downloads']['client']['sha1']!='c51ee711a01fe08367403248f57ab6be85b372ac':raise SystemExit('wrong client')
    candidates={}
    for root in a.jars:
        for path in root.resolve().rglob('*.jar'):candidates.setdefault(path.name,[]).append(path)
    cp=[str(a.client.resolve())]
    for item in meta['libraries']:
        art=item['downloads'].get('artifact')
        if not art:continue
        paths=candidates.get(Path(art['path']).name,[])
        hits=[str(v) for v in paths if sha(v)==art['sha1']]
        if hits:cp.append(hits[0])
    command=str(Path(a.java).resolve()) if '/' in a.java else a.java
    with tempfile.TemporaryDirectory() as t:
        r=subprocess.run([command,'-Xmx600m','--enable-native-access=ALL-UNNAMED','-Djava.awt.headless=true','-cp',os.pathsep.join(cp),str(H/'PackProbe.java'),str(H.parents[1]/'src/main/resources')],cwd=t,text=True,capture_output=True)
    if r.returncode:raise SystemExit((r.stdout+'\n'+r.stderr)[-4000:])
    output=json.loads(r.stdout.strip().splitlines()[-1]);output['official_library_jars_matched']=len(cp)-1
    if output['path_pack_resources']!=11 or not output['partial_alpha_pixels']:raise SystemExit(output)
    if a.out:a.out.write_text(json.dumps(output,indent=2)+'\n')
    print(json.dumps(output))
if __name__=='__main__':main()
