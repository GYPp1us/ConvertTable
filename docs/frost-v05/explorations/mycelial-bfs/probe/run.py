#!/usr/bin/env python3
"""Run the Java 25 Fabric GameTest in a new private Linux test world. No game files in Git."""
import argparse, hashlib, json, os, shutil, subprocess, tempfile, zipfile
from pathlib import Path
from xml.etree import ElementTree as ET
HERE=Path(__file__).resolve().parent
MC='26.4.1'; LOADER='0.20.1'; API='0.170.0+26.4.1'; GT='4.0.56+d014d2f6ed'
MAVEN='https://maven.fabricmc.net'
def checksum(path,name):
    with path.open('rb') as f:return hashlib.file_digest(f,name).hexdigest()
def fetch(url,file,name,val):
    file.parent.mkdir(parents=True,exist_ok=True)
    if file.is_file() and checksum(file,name)==val:return file
    temp=file.with_suffix('.part')
    subprocess.run(['curl','--fail','--silent','--show-error','--location','--retry','2','--max-time','180',url,'-o',temp],check=True)
    if checksum(temp,name)!=val:raise RuntimeError(f'checksum mismatch: {file.name}')
    temp.replace(file);return file
def main():
    p=argparse.ArgumentParser();p.add_argument('--java-home',default=os.getenv('JAVA_HOME'))
    p.add_argument('--cache',type=Path,default=Path.home()/'.cache/frost-myc-2641');p.add_argument('--out',type=Path,required=True)
    a=p.parse_args();a.out=a.out.resolve();a.cache=a.cache.resolve()
    java=[str(Path(a.java_home)/'bin'/n) if a.java_home else (shutil.which(n) or n) for n in ('java','javac','jar')]
    locks=json.loads((HERE/'lock.json').read_text())
    s=fetch(locks['server_url'],a.cache/'server.jar','sha1',locks['server_sha1'])
    jars=[]
    with zipfile.ZipFile(s) as bundle:
        for list_name in ('versions','libraries'):
            for line in bundle.read('META-INF/'+list_name+'.list').decode().splitlines():
                sha,_,rel=line.split('\t')
                if rel.startswith('/') or '..' in Path(rel).parts:raise ValueError('invalid manifest path')
                local=a.cache/list_name/rel;local.parent.mkdir(parents=True,exist_ok=True)
                if not local.exists() or checksum(local,'sha256')!=sha:
                    with bundle.open('META-INF/'+list_name+'/'+rel) as src,local.open('wb') as dst:shutil.copyfileobj(src,dst)
                    if checksum(local,'sha256')!=sha:raise ValueError(rel)
                jars.append(local)
    modjars=[]
    for lib in locks['loader']:
        g,n,v=lib['name'].split(':');rel=g.replace('.','/')+'/'+n+'/'+v+'/'+n+'-'+v+'.jar'
        jars.append(fetch(lib['url']+rel,a.cache/'fabric-loader'/rel,'sha256',lib['sha256']))
    for n,v,sha in [('fabric-api',API,locks['api_sha256']),('fabric-gametest-api-v1',GT,locks['test_sha256'])]:
        modjars.append(fetch(f'{MAVEN}/net/fabricmc/fabric-api/{n}/{v}/{n}-{v}.jar',a.cache/(n+'.jar'),'sha256',sha))
    a.out.mkdir(parents=True,exist_ok=True)
    with tempfile.TemporaryDirectory(prefix='frost-myc-gametest-') as tmp:
        w=Path(tmp);mods=w/'mods';mods.mkdir();classes=w/'classes';classes.mkdir();(w/'reports').mkdir()
        for f in modjars:shutil.copy2(f,mods)
        subprocess.run([java[1],'--release','25','-cp',os.pathsep.join(map(str,jars+modjars)),'-d',classes,*map(str,HERE.glob('*.java'))],check=True)
        shutil.copy2(HERE/'fabric.mod.json',classes)
        subprocess.run([java[2],'cf',mods/'probe.jar','-C',classes,'.'],check=True)
        (w/'server.properties').write_text('server-ip=127.0.0.1\nserver-port=0\nonline-mode=true\nmax-players=0\nenable-query=false\nenable-rcon=false\n')
        cmd=[java[0],'-Xmx850m','-XX:ActiveProcessorCount=2','-Dfabric-api.gametest',
             '-Dfabric-api.gametest.report-file=reports/gametest.xml','-cp',os.pathsep.join(map(str,jars)),
             'net.fabricmc.loader.impl.launch.knot.KnotServer','nogui']
        result=subprocess.run(cmd,cwd=w,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,timeout=300,text=True)
        if result.returncode or not (w/'reports/gametest.xml').exists():
            print(result.stdout[-4000:]);raise SystemExit(result.returncode or 1)
        for f in (w/'reports').iterdir():shutil.copy2(f,a.out/f.name)
        clean=[ln for ln in result.stdout.splitlines() if 'MYC_' in ln or 'required tests passed' in ln or 'GAME TESTS COMPLETE' in ln]
        (a.out/'runtime-log.txt').write_text('\n'.join(clean)+'\n')
        xml=ET.parse(w/'reports/gametest.xml')
        tested=[t.get('name') for t in xml.iter('testcase')]
        if not any(n.startswith('frost_mycelium_probe:') for n in tested) or list(xml.iter('failure')) or list(xml.iter('error')):
            raise SystemExit(f'GameTest failed: {tested}')
        for name in ('myc-receipt.txt','myc-ticks.csv','myc-frontier-ticks.csv'):
            if not (w/'reports'/name).is_file():raise SystemExit('Missing live evidence: '+name)
        print('\n'.join(clean))
if __name__=='__main__':main()
