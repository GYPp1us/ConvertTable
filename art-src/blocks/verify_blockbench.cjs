/** Read-only native codec smoke test with an already installed, offline Blockbench web build. */
const fs = require('node:fs');
const path = require('node:path');
const http = require('node:http');
const { chromium } = require('playwright');
const here = __dirname;
const web = process.env.BLOCKBENCH_WEB;
const chrome = process.env.CHROME;
const output = process.argv[2];
if (!web || !output) throw new Error('Set BLOCKBENCH_WEB to a local unpacked application, and pass an output JSON path.');
(async () => {
 const pending = http.createServer((req,res) => {
   const pathname = new URL(req.url,'http://localhost').pathname;
   const file = path.resolve(web, '.'+(pathname==='/'?'/index.html':pathname));
   if (!file.startsWith(path.resolve(web)+path.sep) || !fs.existsSync(file) || !fs.statSync(file).isFile()) {res.statusCode=404;res.end();return;}
   const ext=path.extname(file);
   res.setHeader('Content-Type',({'.js':'text/javascript','.css':'text/css','.html':'text/html','.png':'image/png','.json':'application/json','.svg':'image/svg+xml'})[ext]||'application/octet-stream');
   fs.createReadStream(file).pipe(res);
 });
 await new Promise(r=>pending.listen(0,'127.0.0.1',r));pending.unref();
 const origin='http://127.0.0.1:'+pending.address().port;
 const browser=await chromium.launch({executablePath:chrome,headless:true,args:['--no-sandbox','--use-gl=angle','--use-angle=swiftshader','--enable-unsafe-swiftshader','--ignore-gpu-blocklist','--disable-background-networking']});
 try {
  const page=await browser.newPage({viewport:{width:1040,height:760}});
  await page.route('**/*',rt=>rt.request().url().startsWith(origin+'/')?rt.continue():rt.abort());
  await page.goto(origin,{waitUntil:'domcontentloaded'});await page.waitForFunction(()=>window.Blockbench&&window.Codecs?.project&&window.Codecs?.java_block);
  const version=await page.evaluate(()=>Blockbench.version);
  const root=path.resolve(here,'../..');const res=path.join(root,'src/main/resources/assets/convert_table/models/block/frost');const rows=[];
  for(const id of fs.readdirSync(path.join(here,'sources')).sort()){
   for(const filename of fs.readdirSync(path.join(here,'sources',id)).sort()){
    const name=filename.replace(/\.bbmodel$/,'');
    const source=JSON.parse(fs.readFileSync(path.join(here,'sources',id,filename)));
    const baked=JSON.parse(fs.readFileSync(path.join(res,id,name+'.json')));
    await page.reload({waitUntil:'domcontentloaded'});
    await page.waitForFunction(()=>window.Blockbench&&window.Codecs?.java_block&&window.Codecs?.project);
    const entry=await page.evaluate(async({source,baked,id,name})=>{
      const pfile=id+'_'+name+'.bbmodel';
      Codecs.project.load(source,{name:pfile,path:pfile},false);
      await new Promise(r=>setTimeout(r,220));
      if(!Cube.all?.length) throw new Error("Editable project loaded no geometry: "+id+"/"+name);
      const exp=Codecs.java_block.compile({raw:true});const project=typeof exp==="string"?JSON.parse(exp):exp;
      const src={format:Format.id,elements:Cube.all.length,groups:Group.all.length,
                 textures:Texture.all.length,valid_bitmaps:Texture.all.filter(t=>t.img.naturalWidth===16&&t.img.naturalHeight===16).length,
                 compiled_elements:project.elements.length};
      // The game asset is loaded by the native Java codec too. Texture references resolve
      // against the pack under audit.py; this isolated web editor cannot browse a pack.
      newProject(Formats.java_block);
      Codecs.java_block.parse(baked,id+'_'+name+'.json');
      const out=Codecs.java_block.compile({raw:true});const edition=typeof out==='string'?JSON.parse(out):out;
      return {src,native:{loaded:Cube.all.length,reexported:edition.elements?.length??0},id,state:name};
    },{source,baked,id,name});
    if(entry.src.format!=='java_block' || entry.src.elements!==source.elements.length || entry.src.compiled_elements!==source.elements.length || entry.src.groups!==source.outliner.length || entry.src.valid_bitmaps!==source.textures.length || entry.native.loaded!==baked.elements.length || entry.native.reexported!==baked.elements.length) throw new Error(JSON.stringify(entry));
    rows.push(entry);

   }
  }
  fs.writeFileSync(output,JSON.stringify({application:'Blockbench',version,scope:'isolated loopback native project/Java codec; external requests blocked',tested:rows.length,rows},null,2)+'\n');
 } finally {await browser.close();pending.close();}
})().catch(err=>{console.error(err);process.exit(1);});
