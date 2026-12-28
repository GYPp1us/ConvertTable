"""Regenerate from empty output directories and compare every shipped source/project/texture."""
from hashlib import sha256
from pathlib import Path
import argparse,json,subprocess,sys,tempfile
from shutil import copy2

ROOT=Path(__file__).resolve().parents[2]
PATHS=['art-src/blocks/sources','src/main/resources/assets/convert_table/blockstates/frost','src/main/resources/assets/convert_table/models/block/frost','src/main/resources/assets/convert_table/textures/block/frost']
def manifest(root):
    return {p.relative_to(root).as_posix():sha256(p.read_bytes()).hexdigest()
            for folder in PATHS for p in sorted((root/folder).rglob('*')) if p.is_file()}
def check():
    with tempfile.TemporaryDirectory() as d:
        clean=Path(d);s=clean/'art-src/blocks';s.mkdir(parents=True)
        for n in ('build.py','forms.py','textiles.py'):copy2(ROOT/'art-src/blocks'/n,s/n)
        subprocess.run([sys.executable,str(s/'build.py')],cwd=clean,check=True)
        checked=manifest(ROOT);generated=manifest(clean)
        if checked!=generated:
            raise RuntimeError('byte mismatch: '+', '.join(sorted(k for k in set(checked)|set(generated) if checked.get(k)!=generated.get(k))))
        digest=sha256(''.join(k+'\t'+v+'\n' for k,v in sorted(checked.items())).encode()).hexdigest()
        return {'identical_files':len(checked),'manifest_sha256':digest,'algorithm':'SHA256(sorted POSIX root-relative path, TAB, SHA256(file), LF)'}
if __name__=='__main__':
    p=argparse.ArgumentParser();p.add_argument('--json',type=Path);a=p.parse_args();r=check();print(r)
    if a.json:a.json.write_text(json.dumps(r,indent=2)+'\n')
